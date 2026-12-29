//! Direct USB Audio Class (UAC 1 / UAC 2) kernel `usbdevfs` transport.
//! Accepts a file descriptor opened by Android's `UsbManager` and streams
//! bit-exact PCM directly to the DAC's isochronous endpoint, bypassing Android's mixer.

use std::collections::VecDeque;
use std::sync::{Arc, Condvar, Mutex};

pub const CANDIDATE_INTS: usize = 17;

#[derive(Debug, Clone, Copy)]
pub struct UsbCandidate {
    pub control_iface: i32,
    pub stream_iface: i32,
    pub alt_setting: i32,
    pub uac2: bool,
    pub clock_id: i32,
    pub data_ep: u8,
    pub data_attrs: u8,
    pub max_packet: usize,
    pub interval: i32,
    pub rate_control: bool,
    pub feedback_ep: Option<u8>,
    pub feedback_max_packet: usize,
    pub sample_rate: u32,
    pub channels: u32,
    pub subslot: u32,
    pub bits: u32,
    pub encoding_code: i32,
}

impl UsbCandidate {
    pub fn decode_list(raw: &[i32]) -> Vec<Self> {
        raw.chunks_exact(CANDIDATE_INTS)
            .map(|c| Self {
                control_iface: c[0],
                stream_iface: c[1],
                alt_setting: c[2],
                uac2: c[3] != 0,
                clock_id: c[4],
                data_ep: (c[5] & 0xFF) as u8,
                data_attrs: (c[6] & 0xFF) as u8,
                max_packet: c[7].max(0) as usize,
                interval: c[8].max(1),
                rate_control: c[9] != 0,
                feedback_ep: if c[10] >= 0 { Some((c[10] & 0xFF) as u8) } else { None },
                feedback_max_packet: c[11].max(0) as usize,
                sample_rate: c[12].max(8000) as u32,
                channels: c[13].clamp(1, 8) as u32,
                subslot: c[14].clamp(2, 4) as u32,
                bits: c[15].clamp(16, 32) as u32,
                encoding_code: c[16],
            })
            .collect()
    }

    pub fn bytes_per_frame(&self) -> usize {
        (self.channels * self.subslot) as usize
    }

    pub fn is_microframe_hs(&self) -> bool {
        let nominal_ms = (self.sample_rate as usize / 1000).max(1) * self.bytes_per_frame().max(1);
        self.uac2 || (self.max_packet > 0 && self.max_packet < nominal_ms)
    }

    pub fn packets_per_sec(&self) -> usize {
        let interval = self.interval.clamp(1, 4) as u32;
        if self.is_microframe_hs() {
            let microframes = 1usize << (interval - 1);
            (8000 / microframes).max(1000)
        } else {
            1000usize
        }
    }

    /// 3-byte UAC1 sampling frequency request payload (little-endian 24-bit Hz).
    pub fn uac1_rate_payload(&self) -> [u8; 3] {
        let r = self.sample_rate;
        [(r & 0xFF) as u8, ((r >> 8) & 0xFF) as u8, ((r >> 16) & 0xFF) as u8]
    }

    /// 4-byte UAC2 sampling frequency request payload (little-endian 32-bit Hz).
    pub fn uac2_rate_payload(&self) -> [u8; 4] {
        self.sample_rate.to_le_bytes()
    }
}

#[derive(Default)]
struct SharedQueue {
    bytes: VecDeque<u8>,
    playing: bool,
    closed: bool,
    frames_played: u64,
    flush_gen: u64,
    error: Option<String>,
}

/// Cross-platform handle wrapper; on Android drives `usbdevfs` ioctls on a real-time worker thread.
pub struct UsbDirectStream {
    pub chosen_index: usize,
    pub candidate: UsbCandidate,
    pub capacity_frames: usize,
    shared: Arc<(Mutex<SharedQueue>, Condvar)>,
    worker: Option<std::thread::JoinHandle<()>>,
    #[cfg(target_os = "android")]
    fd: i32,
}

#[cfg(target_os = "android")]
mod usbdevfs {
    use std::os::raw::{c_int, c_uint, c_ulong, c_void};

    // Linux ARM/ARM64 usbdevfs ioctl numbers
    #[repr(C)]
    pub struct CtrlTransfer {
        pub b_request_type: u8,
        pub b_request: u8,
        pub w_value: u16,
        pub w_index: u16,
        pub w_length: u16,
        pub timeout: u32,
        pub data: *mut c_void,
    }

    #[repr(C)]
    pub struct SetInterface {
        pub interface: c_uint,
        pub altsetting: c_uint,
    }

    #[repr(C)]
    pub struct DisconnectClaim {
        pub interface: c_uint,
        pub flags: c_uint,
        pub driver: [u8; 256],
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    pub struct IsoPacketDesc {
        pub length: c_uint,
        pub actual_length: c_uint,
        pub status: c_uint,
    }

    #[repr(C)]
    pub struct Urb {
        pub type_: u8,
        pub endpoint: u8,
        pub status: c_int,
        pub flags: c_uint,
        pub buffer: *mut c_void,
        pub buffer_length: c_int,
        pub actual_length: c_int,
        pub start_frame: c_int,
        pub number_of_packets: c_int,
        pub error_count: c_int,
        pub signr: c_uint,
        pub usercontext: *mut c_void,
    }

    pub const USBDEVFS_URB_TYPE_ISO: u8 = 0;
    pub const USBDEVFS_URB_ISO_ASAP: c_uint = 0x02;

    const fn ioc(dir: u32, ty: u8, nr: u8, size: usize) -> c_ulong {
        ((dir as c_ulong) << 30)
            | ((ty as c_ulong) << 8)
            | (nr as c_ulong)
            | ((size as c_ulong) << 16)
    }

    pub const USBDEVFS_CONTROL: c_ulong = ioc(3, b'U', 0, std::mem::size_of::<CtrlTransfer>());
    pub const USBDEVFS_SETINTERFACE: c_ulong = ioc(2, b'U', 4, std::mem::size_of::<SetInterface>());
    pub const USBDEVFS_SUBMITURB: c_ulong = ioc(2, b'U', 10, std::mem::size_of::<Urb>());
    pub const USBDEVFS_DISCARDURB: c_ulong = ioc(0, b'U', 11, 0);
    pub const USBDEVFS_REAPURBNDELAY: c_ulong = ioc(1, b'U', 13, std::mem::size_of::<*mut c_void>());
    pub const USBDEVFS_RELEASEINTERFACE: c_ulong = ioc(2, b'U', 16, std::mem::size_of::<c_uint>());
    pub const USBDEVFS_DISCONNECT_CLAIM: c_ulong = ioc(2, b'U', 27, std::mem::size_of::<DisconnectClaim>());

    extern "C" {
        pub fn ioctl(fd: c_int, request: c_ulong, ...) -> c_int;
    }
}

impl UsbDirectStream {
    #[cfg(target_os = "android")]
    pub fn open(fd: i32, raw_candidates: &[i32]) -> Result<Self, String> {
        let candidates = UsbCandidate::decode_list(raw_candidates);
        if candidates.is_empty() {
            return Err("No USB audio candidates supplied".into());
        }
        if fd < 0 {
            return Err("Invalid USB file descriptor".into());
        }

        let mut errors = Vec::new();
        for (idx, cand) in candidates.iter().enumerate() {
            match Self::try_claim_and_configure(fd, cand) {
                Ok(()) => {
                    let capacity_frames = (cand.sample_rate as usize / 2).max(4096);
                    let shared = Arc::new((
                        Mutex::new(SharedQueue {
                            bytes: VecDeque::with_capacity(capacity_frames * cand.bytes_per_frame()),
                            ..Default::default()
                        }),
                        Condvar::new(),
                    ));
                    let shared_bg = Arc::clone(&shared);
                    let cand_copy = *cand;
                    let worker = std::thread::Builder::new()
                        .name("orca-usb-dac".into())
                        .spawn(move || Self::worker_loop(fd, cand_copy, shared_bg))
                        .map_err(|e| format!("Failed to spawn USB worker thread: {e}"))?;

                    return Ok(Self {
                        chosen_index: idx,
                        candidate: *cand,
                        capacity_frames,
                        shared,
                        worker: Some(worker),
                        fd,
                    });
                }
                Err(e) => {
                    errors.push(format!("alt{}: {e}", cand.alt_setting));
                }
            }
        }

        Err(format!("Unable to claim USB DAC: {}", errors.join("; ")))
    }

    #[cfg(not(target_os = "android"))]
    pub fn open(_fd: i32, raw_candidates: &[i32]) -> Result<Self, String> {
        let candidates = UsbCandidate::decode_list(raw_candidates);
        if candidates.is_empty() {
            return Err("No USB audio candidates supplied".into());
        }
        Err("Direct USBDEVFS output is only supported on Android hosts".into())
    }

    #[cfg(target_os = "android")]
    fn try_claim_and_configure(fd: i32, c: &UsbCandidate) -> Result<(), String> {
        unsafe {
            // Claim control interface (detach kernel snd-usb-audio cleanly)
            let mut dc_ctrl = usbdevfs::DisconnectClaim {
                interface: c.control_iface as u32,
                flags: 0,
                driver: [0; 256],
            };
            let _ = usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_DISCONNECT_CLAIM, &mut dc_ctrl);

            // Claim streaming interface
            let mut dc_stream = usbdevfs::DisconnectClaim {
                interface: c.stream_iface as u32,
                flags: 0,
                driver: [0; 256],
            };
            if usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_DISCONNECT_CLAIM, &mut dc_stream) < 0 {
                return Err(format!("USBDEVFS_DISCONNECT_CLAIM iface {} failed", c.stream_iface));
            }

            // Select streaming alternate setting matching PCM bit depth & channels
            let set_if = usbdevfs::SetInterface {
                interface: c.stream_iface as u32,
                altsetting: c.alt_setting as u32,
            };
            if usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_SETINTERFACE, &set_if) < 0 {
                return Err(format!("USBDEVFS_SETINTERFACE {} alt {} failed", c.stream_iface, c.alt_setting));
            }

            // Program hardware clock sample rate cleanly
            if c.uac2 && c.clock_id >= 0 {
                let mut rate_bytes = c.uac2_rate_payload();
                let mut ctrl = usbdevfs::CtrlTransfer {
                    b_request_type: 0x21, // Host-to-device, Class, Interface
                    b_request: 0x01,      // CUR
                    w_value: 0x0100,      // CS_SAM_FREQ_CONTROL
                    w_index: (((c.clock_id as u16) << 8) | (c.control_iface as u16 & 0xFF)),
                    w_length: 4,
                    timeout: 500,
                    data: rate_bytes.as_mut_ptr() as *mut std::os::raw::c_void,
                };
                if usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_CONTROL, &mut ctrl) < 0 {
                    return Err(format!("UAC2 clock {} rate {}Hz failed", c.clock_id, c.sample_rate));
                }
            } else if !c.uac2 && c.rate_control {
                let mut rate_bytes = c.uac1_rate_payload();
                let mut ctrl = usbdevfs::CtrlTransfer {
                    b_request_type: 0x22, // Host-to-device, Class, Endpoint
                    b_request: 0x01,      // SET_CUR
                    w_value: 0x0100,      // SAMPLING_FREQ_CONTROL
                    w_index: c.data_ep as u16,
                    w_length: 3,
                    timeout: 500,
                    data: rate_bytes.as_mut_ptr() as *mut std::os::raw::c_void,
                };
                if usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_CONTROL, &mut ctrl) < 0 {
                    return Err(format!("UAC1 ep rate {}Hz failed", c.sample_rate));
                }
            }
            Ok(())
        }
    }

    #[cfg(target_os = "android")]
    fn worker_loop(fd: i32, cand: UsbCandidate, shared: Arc<(Mutex<SharedQueue>, Condvar)>) {
        // Queue 8 URBs targeting ~4 ms per URB (~32 ms in-flight kernel ring) to avoid scheduler XRUNs.
        const NUM_URBS: usize = 8;
        let frame_bytes = cand.bytes_per_frame().max(4);
        let packets_per_sec = cand.packets_per_sec();
        let pkts_per_urb = ((packets_per_sec * 4) / 1000).clamp(4, 32);
        let max_frames_per_pkt = (cand.sample_rate as usize + packets_per_sec - 1) / packets_per_sec;
        let pkt_bytes_max = cand.max_packet.max(max_frames_per_pkt * frame_bytes);
        let prefill_bytes = ((cand.sample_rate as usize / 40).max(256)) * frame_bytes; // ~25 ms startup cushion

        // Layout: [Urb header] followed immediately by [IsoPacketDesc; pkts_per_urb] in raw memory
        let urb_hdr_size = std::mem::size_of::<usbdevfs::Urb>();
        let desc_size = std::mem::size_of::<usbdevfs::IsoPacketDesc>();
        let total_urb_bytes = urb_hdr_size + desc_size * pkts_per_urb;

        struct IsoSlot {
            urb_mem: Vec<u8>,
            data_buf: Vec<u8>,
            inflight: bool,
            frames_in_urb: u64,
            flush_gen: u64,
        }

        let mut slots: Vec<IsoSlot> = (0..NUM_URBS)
            .map(|_| IsoSlot {
                urb_mem: vec![0u8; total_urb_bytes],
                data_buf: vec![0u8; pkts_per_urb * pkt_bytes_max],
                inflight: false,
                frames_in_urb: 0,
                flush_gen: 0,
            })
            .collect();

        let mut frame_acc: usize = 0;
        let mut last_flush_gen: u64 = 0;
        let mut prefilling = true;

        loop {
            let (should_stop, is_playing, cur_flush_gen, buffered_bytes) = {
                let (lock, cv) = &*shared;
                let mut q = lock.lock().unwrap();
                while !q.closed && !q.playing {
                    prefilling = true;
                    q = cv.wait(q).unwrap();
                }
                (q.closed, q.playing, q.flush_gen, q.bytes.len())
            };
            if should_stop {
                break;
            }
            if !is_playing {
                continue;
            }

            if cur_flush_gen != last_flush_gen {
                // Discard any inflight pre-flush URBs cleanly so seek resets don't bleed old audio
                unsafe {
                    for slot in &mut slots {
                        if slot.inflight {
                            let _ = usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_DISCARDURB, slot.urb_mem.as_mut_ptr());
                        }
                    }
                }
                frame_acc = 0;
                last_flush_gen = cur_flush_gen;
                prefilling = true;
            }

            // Reap completed URBs
            loop {
                let mut reaped: *mut usbdevfs::Urb = std::ptr::null_mut();
                let rc = unsafe { usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_REAPURBNDELAY, &mut reaped) };
                if rc < 0 || reaped.is_null() {
                    break;
                }
                for slot in &mut slots {
                    if slot.urb_mem.as_ptr() as *mut usbdevfs::Urb == reaped {
                        slot.inflight = false;
                        if slot.frames_in_urb > 0 && slot.flush_gen == last_flush_gen {
                            let (lock, _) = &*shared;
                            if let Ok(mut q) = lock.lock() {
                                if q.flush_gen == slot.flush_gen {
                                    q.frames_played += slot.frames_in_urb;
                                }
                            }
                        }
                        slot.frames_in_urb = 0;
                        break;
                    }
                }
            }

            // Wait briefly for initial ~25 ms buffer cushion on start/seek before firing URBs
            let any_inflight = slots.iter().any(|s| s.inflight);
            if prefilling && !any_inflight && buffered_bytes < prefill_bytes {
                std::thread::sleep(std::time::Duration::from_millis(2));
                continue;
            }
            prefilling = false;

            // Fill & submit idle URBs using an exact Bresenham phase accumulator
            let mut inflight_count = slots.iter().filter(|s| s.inflight).count();
            for slot in &mut slots {
                if slot.inflight {
                    continue;
                }

                // Determine exact byte length for each packet in this URB
                let mut pkt_bytes = Vec::with_capacity(pkts_per_urb);
                let mut urb_total_bytes = 0usize;
                for _ in 0..pkts_per_urb {
                    frame_acc += cand.sample_rate as usize;
                    let mut pk_frames = frame_acc / packets_per_sec;
                    frame_acc %= packets_per_sec;
                    let max_fit = pkt_bytes_max / frame_bytes;
                    if max_fit > 0 && pk_frames > max_fit {
                        pk_frames = max_fit;
                    }
                    let b = pk_frames * frame_bytes;
                    pkt_bytes.push(b);
                    urb_total_bytes += b;
                }
                if urb_total_bytes == 0 || urb_total_bytes > slot.data_buf.len() {
                    continue;
                }

                let urb_audio_frames: u64;
                let slot_gen: u64;
                {
                    let (lock, cv) = &*shared;
                    let mut q = lock.lock().unwrap();
                    if q.closed || !q.playing || q.flush_gen != last_flush_gen {
                        break;
                    }
                    if q.bytes.is_empty() && inflight_count > 0 {
                        // Let in-flight URBs keep hardware clocked while waiting for next decoded chunk
                        break;
                    }
                    let avail_frames = (q.bytes.len() / frame_bytes) * frame_bytes;
                    let copy_bytes = avail_frames.min(urb_total_bytes);
                    for i in 0..copy_bytes {
                        if let Some(b) = q.bytes.pop_front() {
                            slot.data_buf[i] = b;
                        }
                    }
                    if copy_bytes < urb_total_bytes {
                        slot.data_buf[copy_bytes..urb_total_bytes].fill(0);
                    }
                    urb_audio_frames = (copy_bytes / frame_bytes) as u64;
                    slot_gen = q.flush_gen;
                    cv.notify_all();
                }

                unsafe {
                    let urb_ptr = slot.urb_mem.as_mut_ptr() as *mut usbdevfs::Urb;
                    *urb_ptr = usbdevfs::Urb {
                        type_: usbdevfs::USBDEVFS_URB_TYPE_ISO,
                        endpoint: cand.data_ep,
                        status: 0,
                        flags: usbdevfs::USBDEVFS_URB_ISO_ASAP,
                        buffer: slot.data_buf.as_mut_ptr() as *mut std::os::raw::c_void,
                        buffer_length: urb_total_bytes as i32,
                        actual_length: 0,
                        start_frame: 0,
                        number_of_packets: pkts_per_urb as i32,
                        error_count: 0,
                        signr: 0,
                        usercontext: std::ptr::null_mut(),
                    };
                    let pkts_ptr = slot.urb_mem.as_mut_ptr().add(urb_hdr_size) as *mut usbdevfs::IsoPacketDesc;
                    for (p, &pb) in pkt_bytes.iter().enumerate() {
                        *pkts_ptr.add(p) = usbdevfs::IsoPacketDesc {
                            length: pb as u32,
                            actual_length: 0,
                            status: 0,
                        };
                    }
                    if usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_SUBMITURB, urb_ptr) < 0 {
                        let (lock, _) = &*shared;
                        if let Ok(mut q) = lock.lock() {
                            q.error = Some("USB isochronous transfer failed (device unplugged?)".into());
                            q.closed = true;
                        }
                        break;
                    }
                    slot.inflight = true;
                    slot.frames_in_urb = urb_audio_frames;
                    slot.flush_gen = slot_gen;
                    inflight_count += 1;
                }
            }

            std::thread::sleep(std::time::Duration::from_millis(1));
        }

        // Discard inflight URBs & release interfaces cleanly
        unsafe {
            for slot in &mut slots {
                if slot.inflight {
                    let _ = usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_DISCARDURB, slot.urb_mem.as_mut_ptr());
                }
            }
            let mut iface = cand.stream_iface as u32;
            let _ = usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_RELEASEINTERFACE, &mut iface);
            let mut ctrl = cand.control_iface as u32;
            let _ = usbdevfs::ioctl(fd, usbdevfs::USBDEVFS_RELEASEINTERFACE, &mut ctrl);
        }
    }

    pub fn write(&self, data: &[u8]) -> Result<usize, String> {
        let frame_bytes = self.candidate.bytes_per_frame().max(1);
        let max_bytes = self.capacity_frames * frame_bytes;
        let (lock, _) = &*self.shared;
        let mut q = lock.lock().map_err(|_| "USB mutex poisoned".to_string())?;
        if let Some(ref e) = q.error {
            return Err(e.clone());
        }
        let room = (max_bytes.saturating_sub(q.bytes.len()) / frame_bytes) * frame_bytes;
        let to_copy = (data.len().min(room) / frame_bytes) * frame_bytes;
        q.bytes.extend(&data[..to_copy]);
        Ok(to_copy)
    }

    pub fn set_playing(&self, playing: bool) {
        let (lock, cv) = &*self.shared;
        if let Ok(mut q) = lock.lock() {
            q.playing = playing;
            cv.notify_all();
        }
    }

    pub fn flush(&self) {
        let (lock, cv) = &*self.shared;
        if let Ok(mut q) = lock.lock() {
            q.bytes.clear();
            q.frames_played = 0;
            q.flush_gen += 1;
            cv.notify_all();
        }
    }

    pub fn frames_played(&self) -> u64 {
        let (lock, _) = &*self.shared;
        lock.lock().map(|q| q.frames_played).unwrap_or(0)
    }

    #[cfg(target_os = "android")]
    pub fn control_transfer(
        &self,
        input: bool,
        request: u8,
        value: u16,
        index: u16,
        data: &mut [u8],
    ) -> Result<(), String> {
        let req_type = if input { 0xA1 } else { 0x21 };
        let mut ctrl = usbdevfs::CtrlTransfer {
            b_request_type: req_type,
            b_request: request,
            w_value: value,
            w_index: index,
            w_length: data.len() as u16,
            timeout: 500,
            data: data.as_mut_ptr() as *mut std::os::raw::c_void,
        };
        let rc = unsafe { usbdevfs::ioctl(self.fd, usbdevfs::USBDEVFS_CONTROL, &mut ctrl) };
        if rc < 0 {
            Err("USB control transfer failed".into())
        } else {
            Ok(())
        }
    }

    #[cfg(not(target_os = "android"))]
    pub fn control_transfer(
        &self,
        _input: bool,
        _request: u8,
        _value: u16,
        _index: u16,
        _data: &mut [u8],
    ) -> Result<(), String> {
        Err("USB control transfer only available on Android".into())
    }
}

impl Drop for UsbDirectStream {
    fn drop(&mut self) {
        {
            let (lock, cv) = &*self.shared;
            if let Ok(mut q) = lock.lock() {
                q.closed = true;
                cv.notify_all();
            }
        }
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_usb_candidate_and_clock_payloads() {
        let raw = [
            0, 1, 2, 1, 41, 0x03, 0x05, 576, 1, 1, 0x83, 4, 96000, 2, 4, 24, 3
        ];
        let parsed = UsbCandidate::decode_list(&raw);
        assert_eq!(parsed.len(), 1);
        assert_eq!(parsed[0].sample_rate, 96000);
        assert_eq!(parsed[0].bytes_per_frame(), 8);
        assert_eq!(parsed[0].uac2_rate_payload(), 96000u32.to_le_bytes());
        assert_eq!(parsed[0].uac1_rate_payload(), [0x00, 0x77, 0x01]);
        assert!(parsed[0].is_microframe_hs());
        assert_eq!(parsed[0].packets_per_sec(), 8000);
    }

    #[test]
    fn computes_exact_packets_per_sec_for_full_and_high_speed() {
        let raw = [
            // Full-speed UAC1: 44100 Hz, 2ch, 16-bit (frame=4B), interval=1, maxPacket=180
            0, 1, 1, 0, 0, 0x01, 0x05, 180, 1, 1, -1, 0, 44100, 2, 2, 16, 0,
            // High-speed UAC2: 44100 Hz, interval=1 -> 8000 pkt/s
            0, 1, 2, 1, 41, 0x03, 0x05, 64, 1, 1, 0x83, 4, 44100, 2, 4, 24, 3,
        ];
        let parsed = UsbCandidate::decode_list(&raw);
        assert_eq!(parsed[0].packets_per_sec(), 1000);
        assert_eq!(parsed[1].packets_per_sec(), 8000);
    }
}
