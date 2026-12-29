//! Verified AAudio Exclusive mode output via dynamic `libaaudio.so` lookup.
//! Never accepts a silently-downgraded `SHARED` stream.

#[cfg(target_os = "android")]
mod android_impl {
    use std::ffi::{CStr, CString};
    use std::os::raw::{c_char, c_int, c_void};
    use std::sync::atomic::{AtomicI64, Ordering};

    const AAUDIO_OK: i32 = 0;
    const AAUDIO_DIRECTION_OUTPUT: i32 = 0;
    const AAUDIO_SHARING_MODE_EXCLUSIVE: i32 = 0;
    const AAUDIO_PERFORMANCE_MODE_NONE: i32 = 10;
    const AAUDIO_PERFORMANCE_MODE_LOW_LATENCY: i32 = 12;
    const AAUDIO_USAGE_MEDIA: i32 = 1;
    const AAUDIO_CONTENT_TYPE_MUSIC: i32 = 2;

    pub const AAUDIO_FORMAT_PCM_I16: i32 = 1;
    #[allow(dead_code)]
    pub const AAUDIO_FORMAT_PCM_FLOAT: i32 = 2;
    pub const AAUDIO_FORMAT_PCM_I24_PACKED: i32 = 3;
    pub const AAUDIO_FORMAT_PCM_I32: i32 = 4;

    const RTLD_NOW: c_int = 2;

    extern "C" {
        fn dlopen(filename: *const c_char, flag: c_int) -> *mut c_void;
        fn dlsym(handle: *mut c_void, symbol: *const c_char) -> *mut c_void;
    }

    type FnCreateBuilder = unsafe extern "C" fn(*mut *mut c_void) -> i32;
    type FnDeleteBuilder = unsafe extern "C" fn(*mut c_void) -> i32;
    type FnBuilderSetI32 = unsafe extern "C" fn(*mut c_void, i32);
    type FnBuilderOpen = unsafe extern "C" fn(*mut c_void, *mut *mut c_void) -> i32;
    type FnStreamGetI32 = unsafe extern "C" fn(*mut c_void) -> i32;
    type FnStreamSetI32 = unsafe extern "C" fn(*mut c_void, i32) -> i32;
    type FnStreamCmd = unsafe extern "C" fn(*mut c_void) -> i32;
    type FnStreamWrite = unsafe extern "C" fn(*mut c_void, *const c_void, i32, i64) -> i32;
    type FnStreamGetFrames = unsafe extern "C" fn(*mut c_void) -> i64;

    struct AAudioApi {
        create_builder: FnCreateBuilder,
        delete_builder: FnDeleteBuilder,
        set_direction: FnBuilderSetI32,
        set_sharing_mode: FnBuilderSetI32,
        set_performance_mode: FnBuilderSetI32,
        set_buffer_capacity: Option<FnBuilderSetI32>,
        set_usage: Option<FnBuilderSetI32>,
        set_content_type: Option<FnBuilderSetI32>,
        set_sample_rate: FnBuilderSetI32,
        set_channel_count: FnBuilderSetI32,
        set_format: FnBuilderSetI32,
        set_device_id: FnBuilderSetI32,
        open_stream: FnBuilderOpen,
        close_stream: FnStreamCmd,
        request_start: FnStreamCmd,
        request_pause: Option<FnStreamCmd>,
        request_flush: Option<FnStreamCmd>,
        get_sharing_mode: FnStreamGetI32,
        get_sample_rate: FnStreamGetI32,
        get_channel_count: FnStreamGetI32,
        get_format: FnStreamGetI32,
        get_device_id: FnStreamGetI32,
        get_frames_per_burst: Option<FnStreamGetI32>,
        get_buffer_capacity: Option<FnStreamGetI32>,
        set_buffer_size: Option<FnStreamSetI32>,
        get_frames_read: FnStreamGetFrames,
        write: FnStreamWrite,
    }

    unsafe fn sym(lib: *mut c_void, name: &str) -> Result<*mut c_void, String> {
        let cname = CString::new(name).map_err(|_| name.to_string())?;
        let ptr = dlsym(lib, cname.as_ptr());
        if ptr.is_null() {
            Err(format!("Missing AAudio symbol: {name}"))
        } else {
            Ok(ptr)
        }
    }

    unsafe fn sym_opt(lib: *mut c_void, name: &str) -> Option<*mut c_void> {
        let cname = CString::new(name).ok()?;
        let ptr = dlsym(lib, cname.as_ptr());
        if ptr.is_null() { None } else { Some(ptr) }
    }

    impl AAudioApi {
        fn load() -> Result<Self, String> {
            unsafe {
                let lib_name = CStr::from_bytes_with_nul(b"libaaudio.so\0").unwrap();
                let lib = dlopen(lib_name.as_ptr(), RTLD_NOW);
                if lib.is_null() {
                    return Err("libaaudio.so unavailable on this Android version".into());
                }
                Ok(Self {
                    create_builder: std::mem::transmute(sym(lib, "AAudio_createStreamBuilder")?),
                    delete_builder: std::mem::transmute(sym(lib, "AAudioStreamBuilder_delete")?),
                    set_direction: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setDirection")?),
                    set_sharing_mode: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setSharingMode")?),
                    set_performance_mode: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setPerformanceMode")?),
                    set_buffer_capacity: sym_opt(lib, "AAudioStreamBuilder_setBufferCapacityInFrames").map(|p| std::mem::transmute(p)),
                    set_usage: sym_opt(lib, "AAudioStreamBuilder_setUsage").map(|p| std::mem::transmute(p)),
                    set_content_type: sym_opt(lib, "AAudioStreamBuilder_setContentType").map(|p| std::mem::transmute(p)),
                    set_sample_rate: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setSampleRate")?),
                    set_channel_count: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setChannelCount")?),
                    set_format: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setFormat")?),
                    set_device_id: std::mem::transmute(sym(lib, "AAudioStreamBuilder_setDeviceId")?),
                    open_stream: std::mem::transmute(sym(lib, "AAudioStreamBuilder_openStream")?),
                    close_stream: std::mem::transmute(sym(lib, "AAudioStream_close")?),
                    request_start: std::mem::transmute(sym(lib, "AAudioStream_requestStart")?),
                    request_pause: sym_opt(lib, "AAudioStream_requestPause").map(|p| std::mem::transmute(p)),
                    request_flush: sym_opt(lib, "AAudioStream_requestFlush").map(|p| std::mem::transmute(p)),
                    get_sharing_mode: std::mem::transmute(sym(lib, "AAudioStream_getSharingMode")?),
                    get_sample_rate: std::mem::transmute(sym(lib, "AAudioStream_getSampleRate")?),
                    get_channel_count: std::mem::transmute(sym(lib, "AAudioStream_getChannelCount")?),
                    get_format: std::mem::transmute(sym(lib, "AAudioStream_getFormat")?),
                    get_device_id: std::mem::transmute(sym(lib, "AAudioStream_getDeviceId")?),
                    get_frames_per_burst: sym_opt(lib, "AAudioStream_getFramesPerBurst").map(|p| std::mem::transmute(p)),
                    get_buffer_capacity: sym_opt(lib, "AAudioStream_getBufferCapacityInFrames").map(|p| std::mem::transmute(p)),
                    set_buffer_size: sym_opt(lib, "AAudioStream_setBufferSizeInFrames").map(|p| std::mem::transmute(p)),
                    get_frames_read: std::mem::transmute(sym(lib, "AAudioStream_getFramesRead")?),
                    write: std::mem::transmute(sym(lib, "AAudioStream_write")?),
                })
            }
        }
    }

    pub struct AAudioExclusiveStream {
        api: AAudioApi,
        stream: *mut c_void,
        pub sample_rate: i32,
        pub channels: i32,
        pub format: i32,
        pub bytes_per_frame: i32,
        pub device_id: i32,
        written_frames: AtomicI64,
        flush_baseline_frames: AtomicI64,
    }

    unsafe impl Send for AAudioExclusiveStream {}
    unsafe impl Sync for AAudioExclusiveStream {}

    impl AAudioExclusiveStream {
        pub fn open(rate: i32, channels: i32, precision_bits: i32, device_id: i32) -> Result<Self, String> {
            let api = AAudioApi::load()?;
            let mut candidate_formats = Vec::new();
            if precision_bits <= 16 {
                candidate_formats.push((AAUDIO_FORMAT_PCM_I16, 2));
            }
            if precision_bits <= 24 {
                candidate_formats.push((AAUDIO_FORMAT_PCM_I24_PACKED, 3));
            }
            candidate_formats.push((AAUDIO_FORMAT_PCM_I32, 4));

            let mut reasons = Vec::new();
            // Prefer NONE (normal glitch-free buffer) before LOW_LATENCY for music playback
            for perf_mode in [AAUDIO_PERFORMANCE_MODE_NONE, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY] {
                for &(fmt, bytes_per_sample) in &candidate_formats {
                    unsafe {
                        let mut builder: *mut c_void = std::ptr::null_mut();
                        let res = (api.create_builder)(&mut builder);
                        if res != AAUDIO_OK || builder.is_null() {
                            return Err(format!("AAudio_createStreamBuilder failed: {res}"));
                        }
                        (api.set_direction)(builder, AAUDIO_DIRECTION_OUTPUT);
                        (api.set_sharing_mode)(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
                        (api.set_performance_mode)(builder, perf_mode);
                        if let Some(f) = api.set_buffer_capacity {
                            f(builder, (rate / 5).max(8192)); // ~200 ms capacity to prevent XRUN jitter
                        }
                        if let Some(f) = api.set_usage { f(builder, AAUDIO_USAGE_MEDIA); }
                        if let Some(f) = api.set_content_type { f(builder, AAUDIO_CONTENT_TYPE_MUSIC); }
                        (api.set_sample_rate)(builder, rate);
                        (api.set_channel_count)(builder, channels);
                        (api.set_format)(builder, fmt);
                        if device_id > 0 {
                            (api.set_device_id)(builder, device_id);
                        }

                        let mut stream: *mut c_void = std::ptr::null_mut();
                        let open_res = (api.open_stream)(builder, &mut stream);
                        (api.delete_builder)(builder);

                        if open_res != AAUDIO_OK || stream.is_null() {
                            reasons.push(format!("perf={perf_mode}/fmt={fmt}:open={open_res}"));
                            continue;
                        }

                        let actual_sharing = (api.get_sharing_mode)(stream);
                        let actual_rate = (api.get_sample_rate)(stream);
                        let actual_ch = (api.get_channel_count)(stream);
                        let actual_fmt = (api.get_format)(stream);
                        let actual_dev = (api.get_device_id)(stream);

                        let exact = actual_sharing == AAUDIO_SHARING_MODE_EXCLUSIVE
                            && actual_rate == rate
                            && actual_ch == channels
                            && actual_fmt == fmt
                            && (device_id <= 0 || actual_dev == device_id);

                        if exact {
                            if let Some(set_size) = api.set_buffer_size {
                                let burst = api.get_frames_per_burst.map(|f| f(stream)).unwrap_or(192).max(96);
                                let cap = api.get_buffer_capacity.map(|f| f(stream)).unwrap_or(rate / 5).max(burst);
                                let target = ((rate / 10).max(burst * 8)).min(cap);
                                let _ = set_size(stream, target);
                            }
                            let baseline = (api.get_frames_read)(stream).max(0);
                            let _ = (api.request_start)(stream);
                            return Ok(Self {
                                api,
                                stream,
                                sample_rate: actual_rate,
                                channels: actual_ch,
                                format: actual_fmt,
                                bytes_per_frame: bytes_per_sample * actual_ch,
                                device_id: actual_dev,
                                written_frames: AtomicI64::new(0),
                                flush_baseline_frames: AtomicI64::new(baseline),
                            });
                        }

                        reasons.push(format!(
                            "perf={perf_mode}/fmt={fmt}:sharing={actual_sharing}/rate={actual_rate}/ch={actual_ch}/dev={actual_dev}"
                        ));
                        (api.close_stream)(stream);
                    }
                }
            }

            Err(format!("AAudio Exclusive unavailable ({})", reasons.join(", ")))
        }

        pub fn write_bytes(&self, data: &[u8], timeout_ns: i64) -> Result<usize, String> {
            if self.bytes_per_frame <= 0 {
                return Err("Invalid frame size".into());
            }
            let num_frames = (data.len() / self.bytes_per_frame as usize) as i32;
            if num_frames <= 0 {
                return Ok(0);
            }
            let written = unsafe {
                (self.api.write)(self.stream, data.as_ptr() as *const c_void, num_frames, timeout_ns)
            };
            if written < 0 {
                return Err(format!("AAudio write error: {written}"));
            }
            self.written_frames.fetch_add(written as i64, Ordering::Relaxed);
            Ok((written * self.bytes_per_frame) as usize)
        }

        pub fn set_playing(&self, playing: bool) {
            unsafe {
                if playing {
                    let _ = (self.api.request_start)(self.stream);
                } else if let Some(pause) = self.api.request_pause {
                    let _ = pause(self.stream);
                }
            }
        }

        pub fn flush(&self) {
            unsafe {
                if let Some(flush) = self.api.request_flush {
                    let _ = flush(self.stream);
                }
                let baseline = (self.api.get_frames_read)(self.stream).max(0);
                self.flush_baseline_frames.store(baseline, Ordering::Relaxed);
            }
            self.written_frames.store(0, Ordering::Relaxed);
        }

        pub fn frames_played(&self) -> i64 {
            let total = unsafe { (self.api.get_frames_read)(self.stream).max(0) };
            let base = self.flush_baseline_frames.load(Ordering::Relaxed);
            (total - base).max(0)
        }

        pub fn output_bits(&self) -> i32 {
            let ch = self.channels.max(1);
            (self.bytes_per_frame / ch) * 8
        }
    }

    impl Drop for AAudioExclusiveStream {
        fn drop(&mut self) {
            if !self.stream.is_null() {
                unsafe {
                    let _ = (self.api.close_stream)(self.stream);
                }
                self.stream = std::ptr::null_mut();
            }
        }
    }
}

#[cfg(target_os = "android")]
pub use android_impl::AAudioExclusiveStream;

#[cfg(not(target_os = "android"))]
pub struct AAudioExclusiveStream;

#[cfg(not(target_os = "android"))]
impl AAudioExclusiveStream {
    pub fn open(_rate: i32, _channels: i32, _precision: i32, _device_id: i32) -> Result<Self, String> {
        Err("AAudio only available on Android".into())
    }
    pub fn write_bytes(&self, _data: &[u8], _timeout_ns: i64) -> Result<usize, String> { Ok(0) }
    pub fn set_playing(&self, _playing: bool) {}
    pub fn flush(&self) {}
    pub fn frames_played(&self) -> i64 { 0 }
    pub fn output_bits(&self) -> i32 { 0 }
}
