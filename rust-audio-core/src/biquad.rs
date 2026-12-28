use std::f64::consts::PI;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};

use crate::presets::{FilterType, PeqBand, PeqPreset, BUILTIN_PRESETS};

pub const NUM_BANDS: usize = 10;
pub const MAX_CHANNELS: usize = 8;

#[derive(Debug, Clone, Copy, Default)]
struct BiquadCoeffs {
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
}

#[derive(Debug, Clone, Copy, Default)]
struct BiquadState {
    z1: f32,
    z2: f32,
}

impl BiquadState {
    #[inline(always)]
    fn process_sample(&mut self, x: f32, c: &BiquadCoeffs) -> f32 {
        // Direct Form II Transposed in f32 with denormal clamping
        let y = c.b0 * x + self.z1;
        let nz1 = c.b1 * x - c.a1 * y + self.z2;
        let nz2 = c.b2 * x - c.a2 * y;
        self.z1 = if nz1.abs() < 1e-24 { 0.0 } else { nz1 };
        self.z2 = if nz2.abs() < 1e-24 { 0.0 } else { nz2 };
        y
    }

    fn reset(&mut self) {
        self.z1 = 0.0;
        self.z2 = 0.0;
    }
}

/// Computes RBJ cookbook biquad coefficients strictly in f64 to avoid
/// low-frequency coefficient loss at 96 kHz / 192 kHz sample rates.
pub fn compute_rbj_coeffs_f64(band: PeqBand, sample_rate_hz: f64) -> (f32, f32, f32, f32, f32) {
    let sr = sample_rate_hz.max(8_000.0);
    let gain_db = (band.gain_db as f64).clamp(-24.0, 24.0);
    if gain_db.abs() < 1e-4 {
        return (1.0, 0.0, 0.0, 0.0, 0.0);
    }

    let fc = (band.freq_hz as f64).clamp(10.0, sr * 0.48);
    let q = (band.q as f64).clamp(0.1, 20.0);
    let w0 = 2.0 * PI * fc / sr;
    let cos_w0 = w0.cos();
    let sin_w0 = w0.sin();
    let a = 10.0_f64.powf(gain_db / 40.0);

    let (b0, b1, b2, a0, a1, a2) = match band.filter_type {
        FilterType::Peaking => {
            let alpha = sin_w0 / (2.0 * q);
            (
                1.0 + alpha * a,
                -2.0 * cos_w0,
                1.0 - alpha * a,
                1.0 + alpha / a,
                -2.0 * cos_w0,
                1.0 - alpha / a,
            )
        }
        FilterType::LowShelf => {
            let two_sqrt_a_alpha = 2.0 * a.sqrt() * (sin_w0 / 2.0)
                * ((a + 1.0 / a) * (1.0 / q - 1.0) + 2.0).max(0.001).sqrt();
            (
                a * ((a + 1.0) - (a - 1.0) * cos_w0 + two_sqrt_a_alpha),
                2.0 * a * ((a - 1.0) - (a + 1.0) * cos_w0),
                a * ((a + 1.0) - (a - 1.0) * cos_w0 - two_sqrt_a_alpha),
                (a + 1.0) + (a - 1.0) * cos_w0 + two_sqrt_a_alpha,
                -2.0 * ((a - 1.0) + (a + 1.0) * cos_w0),
                (a + 1.0) + (a - 1.0) * cos_w0 - two_sqrt_a_alpha,
            )
        }
        FilterType::HighShelf => {
            let two_sqrt_a_alpha = 2.0 * a.sqrt() * (sin_w0 / 2.0)
                * ((a + 1.0 / a) * (1.0 / q - 1.0) + 2.0).max(0.001).sqrt();
            (
                a * ((a + 1.0) + (a - 1.0) * cos_w0 + two_sqrt_a_alpha),
                -2.0 * a * ((a - 1.0) + (a + 1.0) * cos_w0),
                a * ((a + 1.0) + (a - 1.0) * cos_w0 - two_sqrt_a_alpha),
                (a + 1.0) - (a - 1.0) * cos_w0 + two_sqrt_a_alpha,
                2.0 * ((a - 1.0) - (a + 1.0) * cos_w0),
                (a + 1.0) - (a - 1.0) * cos_w0 - two_sqrt_a_alpha,
            )
        }
    };

    let inv_a0 = 1.0 / a0;
    (
        (b0 * inv_a0) as f32,
        (b1 * inv_a0) as f32,
        (b2 * inv_a0) as f32,
        (a1 * inv_a0) as f32,
        (a2 * inv_a0) as f32,
    )
}

#[inline(always)]
pub fn soft_limit(x: f32) -> f32 {
    let abs = x.abs();
    if abs <= 0.98 {
        x
    } else {
        let excess = abs - 0.98;
        let shaped = 0.98 + 0.01995 * (excess / 0.02).tanh();
        if x < 0.0 { -shaped } else { shaped }
    }
}

struct AtomicBandParams {
    filter_type: AtomicU32, // 0 = LowShelf, 1 = Peaking, 2 = HighShelf
    freq_bits: AtomicU32,
    gain_bits: AtomicU32,
    q_bits: AtomicU32,
}

impl AtomicBandParams {
    fn from_band(b: PeqBand) -> Self {
        Self {
            filter_type: AtomicU32::new(match b.filter_type {
                FilterType::LowShelf => 0,
                FilterType::Peaking => 1,
                FilterType::HighShelf => 2,
            }),
            freq_bits: AtomicU32::new(b.freq_hz.to_bits()),
            gain_bits: AtomicU32::new(b.gain_db.to_bits()),
            q_bits: AtomicU32::new(b.q.to_bits()),
        }
    }

    fn store(&self, b: PeqBand) {
        self.filter_type.store(
            match b.filter_type {
                FilterType::LowShelf => 0,
                FilterType::Peaking => 1,
                FilterType::HighShelf => 2,
            },
            Ordering::Relaxed,
        );
        self.freq_bits.store(b.freq_hz.to_bits(), Ordering::Relaxed);
        self.gain_bits.store(b.gain_db.to_bits(), Ordering::Relaxed);
        self.q_bits.store(b.q.to_bits(), Ordering::Relaxed);
    }

    fn load(&self) -> PeqBand {
        let ft = match self.filter_type.load(Ordering::Relaxed) {
            0 => FilterType::LowShelf,
            2 => FilterType::HighShelf,
            _ => FilterType::Peaking,
        };
        PeqBand {
            filter_type: ft,
            freq_hz: f32::from_bits(self.freq_bits.load(Ordering::Relaxed)),
            gain_db: f32::from_bits(self.gain_bits.load(Ordering::Relaxed)),
            q: f32::from_bits(self.q_bits.load(Ordering::Relaxed)),
        }
    }
}

/// Lock-free 10-band 32-bit float Parametric EQ + Preamp + soft limiter.
pub struct LockFreePeqEngine {
    enabled: AtomicBool,
    preamp_db_bits: AtomicU32,
    sample_rate_bits: AtomicU32,
    channels: AtomicU32,
    param_version: AtomicU64,
    bands: [AtomicBandParams; NUM_BANDS],

    // Audio-thread-exclusive state:
    last_applied_version: u64,
    applied_sample_rate: f64,
    preamp_linear: f32,
    coeffs: [BiquadCoeffs; NUM_BANDS],
    states: [[BiquadState; MAX_CHANNELS]; NUM_BANDS],
}

impl LockFreePeqEngine {
    pub fn new(sample_rate_hz: f32, channel_count: usize) -> Self {
        let flat = BUILTIN_PRESETS[0];
        let mut engine = Self {
            enabled: AtomicBool::new(false),
            preamp_db_bits: AtomicU32::new(flat.preamp_db.to_bits()),
            sample_rate_bits: AtomicU32::new(sample_rate_hz.max(8_000.0).to_bits()),
            channels: AtomicU32::new(channel_count.clamp(1, MAX_CHANNELS) as u32),
            param_version: AtomicU64::new(1),
            bands: std::array::from_fn(|i| AtomicBandParams::from_band(flat.bands[i])),
            last_applied_version: 0,
            applied_sample_rate: sample_rate_hz.max(8_000.0) as f64,
            preamp_linear: 1.0,
            coeffs: [BiquadCoeffs::default(); NUM_BANDS],
            states: [[BiquadState::default(); MAX_CHANNELS]; NUM_BANDS],
        };
        engine.sync_coeffs_if_needed();
        engine
    }

    pub fn set_enabled(&self, enabled: bool) {
        self.enabled.store(enabled, Ordering::Release);
    }

    pub fn is_enabled(&self) -> bool {
        self.enabled.load(Ordering::Acquire)
    }

    pub fn configure(&self, sample_rate_hz: f32, channel_count: usize) {
        self.sample_rate_bits.store(sample_rate_hz.max(8_000.0).to_bits(), Ordering::Relaxed);
        self.channels.store(channel_count.clamp(1, MAX_CHANNELS) as u32, Ordering::Relaxed);
        self.param_version.fetch_add(1, Ordering::Release);
    }

    pub fn apply_preset(&self, preset: &PeqPreset) {
        self.update_all(preset.preamp_db, &preset.bands);
    }

    pub fn update_all(&self, preamp_db: f32, bands: &[PeqBand; NUM_BANDS]) {
        self.preamp_db_bits.store(preamp_db.clamp(-24.0, 6.0).to_bits(), Ordering::Relaxed);
        for (i, band) in bands.iter().enumerate() {
            self.bands[i].store(*band);
        }
        self.param_version.fetch_add(1, Ordering::Release);
    }

    pub fn update_band(&self, index: usize, band: PeqBand) {
        if index < NUM_BANDS {
            self.bands[index].store(band);
            self.param_version.fetch_add(1, Ordering::Release);
        }
    }

    pub fn set_preamp_db(&self, preamp_db: f32) {
        self.preamp_db_bits.store(preamp_db.clamp(-24.0, 6.0).to_bits(), Ordering::Relaxed);
        self.param_version.fetch_add(1, Ordering::Release);
    }

    pub fn reset_states(&mut self) {
        for band_states in &mut self.states {
            for ch in band_states {
                ch.reset();
            }
        }
    }

    fn sync_coeffs_if_needed(&mut self) {
        let ver = self.param_version.load(Ordering::Acquire);
        if ver == self.last_applied_version {
            return;
        }
        let sr = f32::from_bits(self.sample_rate_bits.load(Ordering::Relaxed)) as f64;
        if (sr - self.applied_sample_rate).abs() > 0.5 {
            self.reset_states();
            self.applied_sample_rate = sr;
        }
        let preamp_db = f32::from_bits(self.preamp_db_bits.load(Ordering::Relaxed)) as f64;
        self.preamp_linear = 10.0_f64.powf(preamp_db / 20.0) as f32;

        for i in 0..NUM_BANDS {
            let b = self.bands[i].load();
            let (b0, b1, b2, a1, a2) = compute_rbj_coeffs_f64(b, sr);
            self.coeffs[i] = BiquadCoeffs { b0, b1, b2, a1, a2 };
        }
        self.last_applied_version = ver;
    }

    /// Processes interleaved float32 PCM samples in-place.
    pub fn process_interleaved(&mut self, samples: &mut [f32]) {
        self.sync_coeffs_if_needed();
        if !self.enabled.load(Ordering::Acquire) {
            return;
        }
        let ch_count = (self.channels.load(Ordering::Relaxed) as usize).clamp(1, MAX_CHANNELS);
        let preamp = self.preamp_linear;

        for frame in samples.chunks_exact_mut(ch_count) {
            for (ch, sample) in frame.iter_mut().enumerate() {
                let mut x = *sample * preamp;
                for band in 0..NUM_BANDS {
                    x = self.states[band][ch].process_sample(x, &self.coeffs[band]);
                }
                *sample = soft_limit(x);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn high_sample_rate_f64_coeffs_stay_stable_at_192khz() {
        let mut engine = LockFreePeqEngine::new(192_000.0, 2);
        engine.set_enabled(true);
        engine.apply_preset(&BUILTIN_PRESETS[1]); // Klean SV Silver
        let mut buf = vec![0.0_f32; 4096];
        buf[0] = 0.5;
        buf[1] = 0.5;
        engine.process_interleaved(&mut buf);
        assert!(buf.iter().all(|s| s.is_finite() && s.abs() < 1.0));
        // Tail decays cleanly toward zero
        assert!(buf[4094].abs() < 0.01);
    }

    #[test]
    fn preamp_and_soft_limiter_prevent_clipping() {
        let mut engine = LockFreePeqEngine::new(48_000.0, 2);
        engine.set_enabled(true);
        let boost = PeqBand { filter_type: FilterType::Peaking, freq_hz: 1000.0, gain_db: 12.0, q: 1.0 };
        engine.update_band(0, boost);
        engine.set_preamp_db(0.0);

        let mut samples = (0..1024)
            .map(|i| 0.9 * (2.0 * std::f32::consts::PI * 1000.0 * (i as f32) / 48_000.0).sin())
            .collect::<Vec<_>>();
        engine.process_interleaved(&mut samples);
        assert!(samples.iter().all(|&s| s.is_finite() && s.abs() < 1.0));
    }

    #[test]
    fn lock_free_preamp_attenuates_exact_decibels() {
        let mut engine = LockFreePeqEngine::new(48_000.0, 1);
        engine.set_enabled(true);
        engine.set_preamp_db(-6.0);
        let mut buf = vec![0.5_f32; 64];
        engine.process_interleaved(&mut buf);
        let expected = 0.5_f32 * 10.0_f32.powf(-6.0 / 20.0);
        assert!((buf[32] - expected).abs() < 1e-4);
    }
}
