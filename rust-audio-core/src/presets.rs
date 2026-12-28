#[derive(Debug, Clone, Copy, PartialEq)]
pub enum FilterType { LowShelf, Peaking, HighShelf }

#[derive(Debug, Clone, Copy)]
pub struct PeqBand { pub filter_type: FilterType, pub freq_hz: f32, pub gain_db: f32, pub q: f32 }

#[derive(Debug, Clone, Copy)]
pub struct PeqPreset {
    pub id: &'static str,
    pub brand: &'static str,
    pub name: &'static str,
    pub preamp_db: f32,
    pub bands: [PeqBand; 10],
}

const fn b(filter_type: FilterType, freq_hz: f32, gain_db: f32, q: f32) -> PeqBand {
    PeqBand { filter_type, freq_hz, gain_db, q }
}

use FilterType::{HighShelf as HSC, LowShelf as LSC, Peaking as PK};

pub const BUILTIN_PRESETS: &[PeqPreset] = &[
    // 0. Reference
    PeqPreset { id: "flat_reference", brand: "Reference", name: "Flat Reference", preamp_db: 0.0, bands: [
        b(LSC, 32.0, 0.0, 0.71), b(PK, 64.0, 0.0, 1.41), b(PK, 125.0, 0.0, 1.41), b(PK, 250.0, 0.0, 1.41), b(PK, 500.0, 0.0, 1.41),
        b(PK, 1000.0, 0.0, 1.41), b(PK, 2000.0, 0.0, 1.41), b(PK, 4000.0, 0.0, 1.41), b(PK, 8000.0, 0.0, 1.41), b(HSC, 16000.0, 0.0, 0.71),
    ]},
    // 1-3. Kefine Klean SV (All 3 Nozzles)
    PeqPreset { id: "kefine_klean_sv_silver", brand: "Kefine", name: "Klean SV — Silver Nozzle", preamp_db: -4.0, bands: [
        b(LSC, 35.0, 2.5, 0.70), b(LSC, 95.0, 1.2, 0.71), b(PK, 180.0, -1.0, 1.20), b(PK, 550.0, 0.6, 1.10), b(PK, 1600.0, -0.5, 1.60),
        b(PK, 3000.0, -1.2, 1.80), b(PK, 4800.0, -0.8, 2.20), b(PK, 7200.0, -1.5, 3.20), b(PK, 12500.0, -3.2, 3.50), b(HSC, 15500.0, 0.5, 0.70),
    ]},
    PeqPreset { id: "kefine_klean_sv_black", brand: "Kefine", name: "Klean SV — Black Nozzle", preamp_db: -4.0, bands: [
        b(LSC, 35.0, 3.0, 0.70), b(PK, 80.0, 0.8, 0.90), b(PK, 200.0, -1.2, 1.20), b(PK, 650.0, 0.4, 1.00), b(PK, 1800.0, 0.5, 1.40),
        b(PK, 3200.0, 1.0, 1.60), b(PK, 5200.0, 0.6, 2.00), b(PK, 7500.0, -1.0, 3.00), b(PK, 12500.0, -2.5, 3.50), b(HSC, 15000.0, 0.8, 0.70),
    ]},
    PeqPreset { id: "kefine_klean_sv_gold", brand: "Kefine", name: "Klean SV — Gold Nozzle", preamp_db: -5.0, bands: [
        b(LSC, 40.0, 3.2, 0.70), b(LSC, 105.0, 1.5, 0.71), b(PK, 220.0, -0.6, 1.10), b(PK, 600.0, 1.0, 0.95), b(PK, 1800.0, -1.2, 1.50),
        b(PK, 3100.0, -2.4, 1.70), b(PK, 4800.0, -2.0, 2.00), b(PK, 7500.0, -2.2, 3.00), b(PK, 12500.0, -3.8, 3.50), b(HSC, 15000.0, -1.0, 0.70),
    ]},
    // 4-8. KZ & CCA
    PeqPreset { id: "kz_edx_pro", brand: "KZ", name: "KZ EDX Pro", preamp_db: -5.2, bands: [
        b(LSC, 105.0, -2.8, 0.70), b(PK, 170.0, -3.8, 0.88), b(PK, 420.0, 0.8, 1.10), b(PK, 790.0, 3.2, 1.00), b(PK, 2080.0, -4.2, 2.60),
        b(PK, 3250.0, 4.5, 3.00), b(PK, 5000.0, -2.2, 2.50), b(PK, 7800.0, -2.0, 3.20), b(HSC, 10000.0, -4.2, 0.70), b(PK, 13500.0, -1.5, 2.50),
    ]},
    PeqPreset { id: "kz_castor_pro_bass", brand: "KZ", name: "KZ Castor Pro (Bass Edition)", preamp_db: -3.0, bands: [
        b(LSC, 40.0, 0.5, 0.70), b(PK, 110.0, -2.8, 0.85), b(PK, 220.0, -2.2, 1.10), b(PK, 650.0, 1.0, 1.00), b(PK, 1500.0, 1.6, 1.40),
        b(PK, 3000.0, 2.2, 1.80), b(PK, 5200.0, -1.4, 2.60), b(PK, 8000.0, -1.8, 3.20), b(PK, 11500.0, 1.2, 2.00), b(HSC, 14500.0, 1.0, 0.70),
    ]},
    PeqPreset { id: "kz_castor_pro_harman", brand: "KZ", name: "KZ Castor Pro (Harman)", preamp_db: -4.0, bands: [
        b(LSC, 38.0, 2.8, 0.70), b(PK, 90.0, 1.0, 0.90), b(PK, 200.0, -1.2, 1.15), b(PK, 700.0, 0.6, 1.10), b(PK, 1800.0, -0.6, 1.60),
        b(PK, 3400.0, -1.8, 2.00), b(PK, 5500.0, -1.5, 2.50), b(PK, 8200.0, -2.4, 3.20), b(PK, 12000.0, -1.5, 2.80), b(HSC, 15000.0, 0.5, 0.70),
    ]},
    PeqPreset { id: "kz_zsn_pro_x", brand: "KZ", name: "KZ ZSN Pro X", preamp_db: -3.5, bands: [
        b(LSC, 70.0, -1.5, 0.70), b(PK, 155.0, -3.2, 0.90), b(PK, 450.0, 1.4, 1.10), b(PK, 850.0, 2.5, 1.10), b(PK, 2400.0, -3.8, 2.20),
        b(PK, 3600.0, 1.8, 2.60), b(PK, 4900.0, -3.6, 2.80), b(PK, 8000.0, -4.0, 3.40), b(PK, 11800.0, -2.5, 3.00), b(HSC, 14500.0, -1.5, 0.70),
    ]},
    PeqPreset { id: "cca_cra", brand: "CCA", name: "CCA CRA", preamp_db: -3.0, bands: [
        b(LSC, 60.0, -2.0, 0.70), b(PK, 165.0, -3.5, 0.85), b(PK, 500.0, 1.2, 1.00), b(PK, 880.0, 2.4, 1.10), b(PK, 2100.0, -1.5, 2.00),
        b(PK, 3000.0, 1.5, 2.20), b(PK, 4600.0, -4.2, 2.80), b(PK, 8100.0, -3.8, 3.40), b(PK, 12000.0, -2.8, 3.00), b(HSC, 15000.0, -1.2, 0.70),
    ]},
    // 9-11. Moondrop
    PeqPreset { id: "moondrop_chu_2", brand: "Moondrop", name: "Moondrop Chu II", preamp_db: -3.2, bands: [
        b(LSC, 68.0, 1.5, 0.75), b(LSC, 105.0, -1.8, 0.70), b(PK, 170.0, -2.6, 0.85), b(PK, 750.0, 2.0, 1.00), b(PK, 2300.0, -1.0, 1.80),
        b(PK, 3800.0, -1.8, 1.90), b(PK, 6000.0, 2.4, 2.20), b(PK, 8200.0, -1.4, 3.20), b(HSC, 10000.0, -2.0, 0.70), b(PK, 13500.0, -1.0, 2.50),
    ]},
    PeqPreset { id: "moondrop_aria_2", brand: "Moondrop", name: "Moondrop Aria / Aria 2", preamp_db: -2.8, bands: [
        b(LSC, 38.0, 2.0, 0.70), b(PK, 155.0, -1.6, 1.00), b(PK, 350.0, -0.6, 1.20), b(PK, 780.0, 0.8, 1.10), b(PK, 2200.0, 0.5, 1.60),
        b(PK, 3400.0, -1.0, 2.00), b(PK, 5800.0, 1.2, 2.40), b(PK, 8200.0, -1.6, 3.40), b(PK, 11800.0, 1.8, 2.20), b(HSC, 15000.0, 0.8, 0.70),
    ]},
    PeqPreset { id: "moondrop_blessing_3", brand: "Moondrop", name: "Moondrop Blessing 3", preamp_db: -4.5, bands: [
        b(LSC, 45.0, 2.8, 0.70), b(LSC, 115.0, 1.6, 0.71), b(PK, 260.0, 0.8, 1.10), b(PK, 900.0, -0.4, 1.20), b(PK, 2600.0, -0.8, 1.80),
        b(PK, 4200.0, -1.2, 2.20), b(PK, 6200.0, -1.8, 2.60), b(PK, 8500.0, -1.5, 3.20), b(PK, 12200.0, -2.4, 3.00), b(HSC, 15000.0, -1.0, 0.70),
    ]},
    // 12. Tangzu
    PeqPreset { id: "tangzu_waner_sg", brand: "Tangzu", name: "Tangzu Wan'er S.G", preamp_db: -3.2, bands: [
        b(LSC, 36.0, 2.2, 0.70), b(PK, 110.0, -0.8, 0.90), b(PK, 210.0, -1.8, 1.10), b(PK, 650.0, 0.6, 1.00), b(PK, 1900.0, -0.8, 1.60),
        b(PK, 3100.0, -1.0, 2.00), b(PK, 5400.0, 1.2, 2.20), b(PK, 8000.0, -1.4, 3.20), b(PK, 11800.0, 2.4, 2.00), b(HSC, 14800.0, 1.4, 0.70),
    ]},
    // 13-15. 7Hz
    PeqPreset { id: "7hz_salnotes_zero", brand: "7Hz", name: "7Hz Salnotes Zero", preamp_db: -4.5, bands: [
        b(LSC, 40.0, 3.2, 0.70), b(LSC, 105.0, 1.2, 0.71), b(PK, 240.0, 0.6, 1.10), b(PK, 800.0, 0.4, 1.10), b(PK, 1800.0, -0.6, 1.60),
        b(PK, 3000.0, -1.8, 1.90), b(PK, 5200.0, -1.2, 2.40), b(PK, 8000.0, -2.2, 3.20), b(PK, 12000.0, -1.4, 2.80), b(HSC, 15000.0, 0.6, 0.70),
    ]},
    PeqPreset { id: "7hz_zero_2", brand: "7Hz", name: "7Hz x Crinacle Zero:2", preamp_db: -2.5, bands: [
        b(LSC, 35.0, 0.6, 0.70), b(PK, 105.0, -0.6, 0.90), b(PK, 185.0, -1.4, 1.10), b(PK, 600.0, 0.8, 1.00), b(PK, 1700.0, 0.4, 1.50),
        b(PK, 3100.0, 0.6, 1.80), b(PK, 5600.0, 1.0, 2.20), b(PK, 8000.0, -1.2, 3.40), b(PK, 12000.0, 1.6, 2.00), b(HSC, 15000.0, 1.0, 0.70),
    ]},
    PeqPreset { id: "7hz_timeless", brand: "7Hz", name: "7Hz Timeless", preamp_db: -3.0, bands: [
        b(LSC, 45.0, 0.6, 0.70), b(PK, 145.0, -2.2, 0.95), b(PK, 320.0, -0.8, 1.20), b(PK, 900.0, 2.0, 1.10), b(PK, 2200.0, 1.2, 1.60),
        b(PK, 3600.0, -1.2, 2.00), b(PK, 6200.0, -2.8, 2.60), b(PK, 8400.0, -2.4, 3.20), b(PK, 12500.0, -1.8, 2.80), b(HSC, 15500.0, -0.8, 0.70),
    ]},
    // 16-18. Truthear
    PeqPreset { id: "truthear_zero_red", brand: "Truthear", name: "Truthear x Crinacle Zero:Red", preamp_db: -2.5, bands: [
        b(LSC, 35.0, 1.8, 0.70), b(PK, 95.0, 0.6, 0.90), b(PK, 210.0, -0.8, 1.10), b(PK, 550.0, 0.4, 1.00), b(PK, 1600.0, 0.4, 1.50),
        b(PK, 2900.0, -1.0, 1.80), b(PK, 5200.0, -0.6, 2.40), b(PK, 8000.0, -1.2, 3.40), b(PK, 12000.0, 1.5, 2.20), b(HSC, 15000.0, 0.8, 0.70),
    ]},
    PeqPreset { id: "truthear_hexa", brand: "Truthear", name: "Truthear Hexa", preamp_db: -4.2, bands: [
        b(LSC, 45.0, 3.2, 0.70), b(PK, 130.0, 1.0, 0.90), b(PK, 260.0, 0.6, 1.10), b(PK, 800.0, -0.4, 1.10), b(PK, 2200.0, 0.5, 1.60),
        b(PK, 3600.0, -0.8, 2.00), b(PK, 5800.0, -1.0, 2.50), b(PK, 7800.0, -1.8, 3.20), b(PK, 11500.0, -2.0, 3.00), b(HSC, 14800.0, -0.8, 0.70),
    ]},
    PeqPreset { id: "truthear_hola", brand: "Truthear", name: "Truthear Hola", preamp_db: -3.5, bands: [
        b(LSC, 40.0, 1.2, 0.70), b(PK, 180.0, -2.0, 1.00), b(PK, 420.0, -0.6, 1.20), b(PK, 900.0, 0.8, 1.10), b(PK, 2000.0, 1.4, 1.50),
        b(PK, 3100.0, 2.4, 1.80), b(PK, 5500.0, 1.8, 2.20), b(PK, 8000.0, -1.0, 3.20), b(PK, 11200.0, 2.5, 2.00), b(HSC, 14500.0, 1.5, 0.70),
    ]},
    // 19-21. Simgot
    PeqPreset { id: "simgot_ew200", brand: "Simgot", name: "Simgot EW200", preamp_db: -3.5, bands: [
        b(LSC, 50.0, 2.2, 0.70), b(PK, 140.0, 1.2, 0.90), b(PK, 320.0, 0.8, 1.10), b(PK, 900.0, 0.4, 1.20), b(PK, 2000.0, -1.2, 1.60),
        b(PK, 3200.0, -2.4, 1.80), b(PK, 5500.0, -2.2, 2.40), b(PK, 8000.0, -2.0, 3.20), b(PK, 12000.0, -1.8, 2.80), b(HSC, 15000.0, -0.8, 0.70),
    ]},
    PeqPreset { id: "simgot_ea500_lm", brand: "Simgot", name: "Simgot EA500 LM", preamp_db: -2.8, bands: [
        b(LSC, 40.0, 1.6, 0.70), b(PK, 150.0, -0.8, 1.00), b(PK, 450.0, 1.4, 1.00), b(PK, 1000.0, 0.6, 1.20), b(PK, 2200.0, -1.0, 1.60),
        b(PK, 3200.0, -2.0, 1.90), b(PK, 5200.0, -1.6, 2.40), b(PK, 7200.0, -2.2, 3.00), b(PK, 12000.0, -1.6, 2.80), b(HSC, 15000.0, -0.6, 0.70),
    ]},
    PeqPreset { id: "simgot_supermix_4", brand: "Simgot", name: "Simgot SuperMix 4", preamp_db: -3.2, bands: [
        b(LSC, 45.0, -0.8, 0.70), b(PK, 165.0, 2.2, 0.90), b(PK, 420.0, 1.2, 1.10), b(PK, 1000.0, 0.5, 1.20), b(PK, 2300.0, -1.0, 1.60),
        b(PK, 3500.0, -2.2, 1.90), b(PK, 5800.0, -1.4, 2.50), b(PK, 8200.0, -2.0, 3.20), b(PK, 12200.0, -1.6, 3.00), b(HSC, 15500.0, -0.6, 0.70),
    ]},
    // 22-25. Letshuoer, Kiwi Ears, BLON & QKZ
    PeqPreset { id: "letshuoer_s12_pro", brand: "Letshuoer", name: "Letshuoer S12 Pro", preamp_db: -3.0, bands: [
        b(LSC, 45.0, 0.8, 0.70), b(PK, 155.0, -2.4, 0.90), b(PK, 380.0, 0.6, 1.10), b(PK, 900.0, 2.2, 1.10), b(PK, 2400.0, 1.5, 1.60),
        b(PK, 4800.0, -2.6, 2.20), b(PK, 6600.0, -2.4, 2.60), b(PK, 8200.0, -3.2, 3.20), b(PK, 12000.0, -2.0, 2.80), b(HSC, 15000.0, -1.0, 0.70),
    ]},
    PeqPreset { id: "kiwi_ears_cadenza", brand: "Kiwi Ears", name: "Kiwi Ears Cadenza", preamp_db: -2.5, bands: [
        b(LSC, 35.0, 1.8, 0.70), b(PK, 110.0, -0.6, 0.90), b(PK, 185.0, -1.6, 1.05), b(PK, 650.0, 0.8, 1.00), b(PK, 1900.0, 0.4, 1.50),
        b(PK, 3200.0, -1.0, 1.90), b(PK, 5500.0, 0.8, 2.40), b(PK, 8000.0, -1.5, 3.20), b(PK, 11800.0, 1.8, 2.00), b(HSC, 15000.0, 1.0, 0.70),
    ]},
    PeqPreset { id: "blon_bl03", brand: "BLON", name: "BLON BL-03", preamp_db: -4.0, bands: [
        b(LSC, 40.0, 0.8, 0.70), b(PK, 135.0, -3.2, 0.85), b(PK, 240.0, -2.6, 1.05), b(PK, 700.0, 0.8, 1.00), b(PK, 1800.0, 1.8, 1.40),
        b(PK, 3200.0, 3.0, 1.70), b(PK, 5400.0, 1.5, 2.20), b(PK, 8000.0, -1.8, 3.20), b(PK, 11200.0, 2.6, 2.00), b(HSC, 14500.0, 1.8, 0.70),
    ]},
    PeqPreset { id: "qkz_x_hbb", brand: "QKZ", name: "QKZ x HBB", preamp_db: -4.0, bands: [
        b(LSC, 45.0, -1.0, 0.70), b(PK, 125.0, -3.5, 0.85), b(PK, 230.0, -2.8, 1.05), b(PK, 750.0, 1.0, 1.00), b(PK, 1900.0, 1.8, 1.50),
        b(PK, 3100.0, 3.2, 1.70), b(PK, 5800.0, 2.2, 2.20), b(PK, 8200.0, -1.2, 3.20), b(PK, 11500.0, 2.8, 2.00), b(HSC, 14800.0, 1.6, 0.70),
    ]},
    // 26-28. Sennheiser & ThieAudio
    PeqPreset { id: "sennheiser_ie200", brand: "Sennheiser", name: "Sennheiser IE 200", preamp_db: -3.5, bands: [
        b(LSC, 40.0, 2.6, 0.70), b(PK, 110.0, 0.8, 0.90), b(PK, 220.0, -0.8, 1.10), b(PK, 700.0, 0.5, 1.10), b(PK, 1800.0, 1.2, 1.50),
        b(PK, 2800.0, 2.2, 1.70), b(PK, 5200.0, 0.8, 2.20), b(PK, 7800.0, -2.8, 3.40), b(PK, 11500.0, -1.2, 2.80), b(HSC, 15000.0, 0.6, 0.70),
    ]},
    PeqPreset { id: "sennheiser_ie600", brand: "Sennheiser", name: "Sennheiser IE 600", preamp_db: -2.8, bands: [
        b(LSC, 40.0, -0.6, 0.70), b(PK, 130.0, -0.8, 0.95), b(PK, 450.0, 1.8, 0.95), b(PK, 1000.0, 0.8, 1.20), b(PK, 1800.0, 1.0, 1.50),
        b(PK, 3200.0, -1.2, 1.80), b(PK, 5600.0, -2.4, 2.40), b(PK, 8000.0, -2.6, 3.40), b(PK, 12000.0, -1.6, 3.00), b(HSC, 15500.0, -0.8, 0.70),
    ]},
    PeqPreset { id: "thieaudio_monarch_mk3", brand: "ThieAudio", name: "ThieAudio Monarch MkIII", preamp_db: -2.2, bands: [
        b(LSC, 35.0, -0.5, 0.70), b(PK, 180.0, 1.5, 0.95), b(PK, 550.0, 0.8, 1.10), b(PK, 1200.0, 0.4, 1.20), b(PK, 2400.0, -0.6, 1.70),
        b(PK, 3400.0, -1.2, 2.00), b(PK, 5800.0, -0.8, 2.40), b(PK, 8200.0, -1.0, 3.20), b(PK, 12500.0, -1.8, 3.00), b(HSC, 15500.0, -1.0, 0.70),
    ]},
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn preset_count_is_exact_29() {
        assert_eq!(BUILTIN_PRESETS.len(), 29);
        assert_eq!(BUILTIN_PRESETS[0].id, "flat_reference");
        assert_eq!(BUILTIN_PRESETS[1].id, "kefine_klean_sv_silver");
        assert_eq!(BUILTIN_PRESETS[28].id, "thieaudio_monarch_mk3");
    }
}
