use std::fmt::Write;
use crate::presets::{FilterType, PeqBand, PeqPreset, BUILTIN_PRESETS};

#[derive(Debug, Clone)]
pub struct ParsedAutoEq {
    pub preamp_db: f32,
    pub bands: [PeqBand; 10],
    pub parsed_count: usize,
}

/// Parses Equalizer APO / Squig.link AutoEQ `.txt` format:
/// Preamp: -4.2 dB
/// Filter 1: ON LSC Fc 35.0 Hz Gain 2.5 dB Q 0.70
pub fn parse_autoeq_txt(input: &str) -> Result<ParsedAutoEq, String> {
    let mut preamp_db = 0.0_f32;
    let mut bands: [PeqBand; 10] = BUILTIN_PRESETS[0].bands;
    let mut idx = 0usize;

    for raw_line in input.lines() {
        let line = raw_line.trim();
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        let lower = line.to_ascii_lowercase();
        if lower.starts_with("preamp:") {
            let val_str = lower["preamp:".len()..]
                .replace("db", "")
                .trim()
                .to_string();
            if let Ok(v) = val_str.parse::<f32>() {
                preamp_db = v.clamp(-24.0, 6.0);
            }
            continue;
        }
        if lower.starts_with("filter") && idx < 10 {
            let tokens: Vec<&str> = line.split_whitespace().collect();
            let on = tokens.iter().any(|t| t.eq_ignore_ascii_case("ON"));
            let off = tokens.iter().any(|t| t.eq_ignore_ascii_case("OFF"));
            if off && !on {
                continue;
            }
            let filter_type = if tokens.iter().any(|t| t.eq_ignore_ascii_case("LSC") || t.eq_ignore_ascii_case("LS")) {
                FilterType::LowShelf
            } else if tokens.iter().any(|t| t.eq_ignore_ascii_case("HSC") || t.eq_ignore_ascii_case("HS")) {
                FilterType::HighShelf
            } else {
                FilterType::Peaking
            };

            let mut freq_hz = bands[idx].freq_hz;
            let mut gain_db = 0.0_f32;
            let mut q = if filter_type == FilterType::Peaking { 1.41_f32 } else { 0.71_f32 };

            let mut i = 0;
            while i < tokens.len() {
                let tk = tokens[i];
                if tk.eq_ignore_ascii_case("Fc") && i + 1 < tokens.len() {
                    if let Ok(v) = tokens[i + 1].trim_end_matches(|c: char| !c.is_ascii_digit() && c != '.').parse::<f32>() {
                        freq_hz = v.clamp(10.0, 24000.0);
                    }
                    i += 2;
                } else if tk.eq_ignore_ascii_case("Gain") && i + 1 < tokens.len() {
                    if let Ok(v) = tokens[i + 1].trim_end_matches(|c: char| c.is_ascii_alphabetic()).parse::<f32>() {
                        gain_db = v.clamp(-24.0, 24.0);
                    }
                    i += 2;
                } else if tk.eq_ignore_ascii_case("Q") && i + 1 < tokens.len() {
                    if let Ok(v) = tokens[i + 1].parse::<f32>() {
                        q = v.clamp(0.1, 20.0);
                    }
                    i += 2;
                } else {
                    i += 1;
                }
            }
            bands[idx] = PeqBand { filter_type, freq_hz, gain_db, q };
            idx += 1;
        }
    }

    if idx == 0 {
        return Err("No valid Equalizer APO filter lines found".to_string());
    }
    // Zero out unused trailing bands
    for rest in idx..10 {
        bands[rest].gain_db = 0.0;
    }

    Ok(ParsedAutoEq {
        preamp_db,
        bands,
        parsed_count: idx,
    })
}

pub fn export_autoeq_txt(name: &str, preamp_db: f32, bands: &[PeqBand; 10]) -> String {
    let mut out = String::new();
    let _ = writeln!(out, "# {name}");
    let _ = writeln!(out, "Preamp: {preamp_db:.1} dB");
    for (i, b) in bands.iter().enumerate() {
        let code = match b.filter_type {
            FilterType::LowShelf => "LSC",
            FilterType::Peaking => "PK",
            FilterType::HighShelf => "HSC",
        };
        let _ = writeln!(
            out,
            "Filter {}: ON {} Fc {:.1} Hz Gain {:.1} dB Q {:.2}",
            i + 1,
            code,
            b.freq_hz,
            b.gain_db,
            b.q
        );
    }
    out
}

pub fn preset_to_autoeq_txt(preset: &PeqPreset) -> String {
    export_autoeq_txt(preset.name, preset.preamp_db, &preset.bands)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_squiglink_autoeq_and_roundtrips() {
        let txt = export_autoeq_txt("Klean SV Silver", BUILTIN_PRESETS[1].preamp_db, &BUILTIN_PRESETS[1].bands);
        let parsed = parse_autoeq_txt(&txt).expect("valid AutoEQ txt");
        assert!((parsed.preamp_db - (-4.0)).abs() < 0.01);
        assert_eq!(parsed.parsed_count, 10);
        assert_eq!(parsed.bands[0].filter_type, FilterType::LowShelf);
        assert!((parsed.bands[0].freq_hz - 35.0).abs() < 0.01);
        assert!((parsed.bands[0].gain_db - 2.5).abs() < 0.01);
        assert!((parsed.bands[8].gain_db - (-3.2)).abs() < 0.01);
    }
}
