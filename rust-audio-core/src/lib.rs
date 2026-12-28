#![allow(non_camel_case_types)]

pub mod aaudio;
pub mod autoeq;
pub mod biquad;
pub mod presets;
pub mod usb_dac;

use std::collections::HashMap;
use std::ffi::{c_char, c_void, CStr, CString};
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

use autoeq::{export_autoeq_txt, parse_autoeq_txt};
use biquad::{LockFreePeqEngine, NUM_BANDS};
use presets::{FilterType, PeqBand, BUILTIN_PRESETS};

type JNIEnv = *mut *const JNINativeInterface;
type jint = i32;
type jlong = i64;
type jfloat = f32;
type jboolean = u8;
type jobject = *mut c_void;
type jstring = *mut c_void;
type jbyteArray = *mut c_void;
type jfloatArray = *mut c_void;
type jintArray = *mut c_void;
type jsize = i32;

// Exact 233-slot JNI v1.6 JNINativeInterface table matching Android NDK jni.h.
#[repr(C)]
pub struct JNINativeInterface {
    _reserved0: *mut c_void,                             // 0
    _reserved1: *mut c_void,                             // 1
    _reserved2: *mut c_void,                             // 2
    _reserved3: *mut c_void,                             // 3
    _get_version: *mut c_void,                           // 4
    _define_class: *mut c_void,                          // 5
    _find_class: *mut c_void,                            // 6
    _from_reflected_method: *mut c_void,                 // 7
    _from_reflected_field: *mut c_void,                  // 8
    _to_reflected_method: *mut c_void,                   // 9
    _get_superclass: *mut c_void,                        // 10
    _is_assignable_from: *mut c_void,                    // 11
    _to_reflected_field: *mut c_void,                    // 12
    _throw: *mut c_void,                                 // 13
    _throw_new: *mut c_void,                             // 14
    _exception_occurred: *mut c_void,                    // 15
    _exception_describe: *mut c_void,                    // 16
    _exception_clear: *mut c_void,                       // 17
    _fatal_error: *mut c_void,                           // 18
    _push_local_frame: *mut c_void,                      // 19
    _pop_local_frame: *mut c_void,                       // 20
    _new_global_ref: *mut c_void,                        // 21
    _delete_global_ref: *mut c_void,                     // 22
    _delete_local_ref: *mut c_void,                      // 23
    _is_same_object: *mut c_void,                        // 24
    _new_local_ref: *mut c_void,                         // 25
    _ensure_local_capacity: *mut c_void,                 // 26
    _alloc_object: *mut c_void,                          // 27
    _new_object: *mut c_void,                            // 28
    _new_object_v: *mut c_void,                          // 29
    _new_object_a: *mut c_void,                          // 30
    _get_object_class: *mut c_void,                      // 31
    _is_instance_of: *mut c_void,                        // 32
    _get_method_id: *mut c_void,                         // 33
    _call_obj: [*mut c_void; 30],                        // 34..63 (CallObject..CallVoidA)
    _call_nonvirtual: [*mut c_void; 30],                 // 64..93 (CallNonvirtualObject..CallNonvirtualVoidA)
    _get_field_id: *mut c_void,                          // 94
    _get_field: [*mut c_void; 9],                        // 95..103
    _set_field: [*mut c_void; 9],                        // 104..112
    _get_static_method_id: *mut c_void,                  // 113
    _call_static: [*mut c_void; 30],                     // 114..143
    _get_static_field_id: *mut c_void,                   // 144
    _get_static_field: [*mut c_void; 9],                 // 145..153
    _set_static_field: [*mut c_void; 9],                 // 154..162
    _new_string: *mut c_void,                            // 163
    _get_string_length: *mut c_void,                     // 164
    _get_string_chars: *mut c_void,                      // 165
    _release_string_chars: *mut c_void,                  // 166
    new_string_utf: unsafe extern "C" fn(JNIEnv, *const c_char) -> jstring, // 167
    _get_string_utf_length: *mut c_void,                 // 168
    get_string_utf_chars: unsafe extern "C" fn(JNIEnv, jstring, *mut jboolean) -> *const c_char, // 169
    release_string_utf_chars: unsafe extern "C" fn(JNIEnv, jstring, *const c_char), // 170
    get_array_length: unsafe extern "C" fn(JNIEnv, *mut c_void) -> jsize, // 171
    _new_object_array: *mut c_void,                      // 172
    _get_object_array_element: *mut c_void,              // 173
    _set_object_array_element: *mut c_void,              // 174
    _new_boolean_array: *mut c_void,                     // 175
    new_byte_array: unsafe extern "C" fn(JNIEnv, jsize) -> jbyteArray, // 176
    _new_char_array: *mut c_void,                        // 177
    _new_short_array: *mut c_void,                       // 178
    _new_int_array: *mut c_void,                         // 179
    _new_long_array: *mut c_void,                        // 180
    _new_float_array: *mut c_void,                       // 181
    _new_double_array: *mut c_void,                      // 182
    _get_boolean_array_elements: *mut c_void,            // 183
    get_byte_array_elements: unsafe extern "C" fn(JNIEnv, jbyteArray, *mut jboolean) -> *mut i8, // 184
    _get_char_array_elements: *mut c_void,               // 185
    _get_short_array_elements: *mut c_void,              // 186
    get_int_array_elements: unsafe extern "C" fn(JNIEnv, jintArray, *mut jboolean) -> *mut i32, // 187
    _get_long_array_elements: *mut c_void,               // 188
    get_float_array_elements: unsafe extern "C" fn(JNIEnv, jfloatArray, *mut jboolean) -> *mut f32, // 189
    _get_double_array_elements: *mut c_void,             // 190
    _release_boolean_array_elements: *mut c_void,        // 191
    release_byte_array_elements: unsafe extern "C" fn(JNIEnv, jbyteArray, *mut i8, jint), // 192
    _release_char_array_elements: *mut c_void,           // 193
    _release_short_array_elements: *mut c_void,          // 194
    release_int_array_elements: unsafe extern "C" fn(JNIEnv, jintArray, *mut i32, jint), // 195
    _release_long_array_elements: *mut c_void,           // 196
    release_float_array_elements: unsafe extern "C" fn(JNIEnv, jfloatArray, *mut f32, jint), // 197
    _release_double_array_elements: *mut c_void,         // 198
    _get_boolean_region: *mut c_void,                    // 199
    _get_byte_region: *mut c_void,                       // 200
    _get_char_region: *mut c_void,                       // 201
    _get_short_region: *mut c_void,                      // 202
    _get_int_region: *mut c_void,                        // 203
    _get_long_region: *mut c_void,                       // 204
    _get_float_region: *mut c_void,                      // 205
    _get_double_region: *mut c_void,                     // 206
    _set_boolean_region: *mut c_void,                    // 207
    set_byte_array_region: unsafe extern "C" fn(JNIEnv, jbyteArray, jsize, jsize, *const i8), // 208
    _set_char_array_region: *mut c_void,                 // 209
    _set_short_array_region: *mut c_void,                // 210
    _set_int_array_region: *mut c_void,                  // 211
    _set_long_array_region: *mut c_void,                 // 212
    _set_float_array_region: *mut c_void,                // 213
    _set_double_array_region: *mut c_void,               // 214
    _register_natives: *mut c_void,                      // 215
    _unregister_natives: *mut c_void,                    // 216
    _monitor_enter: *mut c_void,                         // 217
    _monitor_exit: *mut c_void,                          // 218
    _get_java_vm: *mut c_void,                           // 219
    _get_string_region: *mut c_void,                     // 220
    _get_string_utf_region: *mut c_void,                 // 221
    _get_primitive_array_critical: *mut c_void,          // 222
    _release_primitive_array_critical: *mut c_void,      // 223
    _get_string_critical: *mut c_void,                   // 224
    _release_string_critical: *mut c_void,               // 225
    _new_weak_global_ref: *mut c_void,                   // 226
    _delete_weak_global_ref: *mut c_void,                // 227
    _exception_check: *mut c_void,                       // 228
    _new_direct_byte_buffer: *mut c_void,                // 229
    get_direct_buffer_address: unsafe extern "C" fn(JNIEnv, jobject) -> *mut c_void, // 230
    _get_direct_buffer_capacity: *mut c_void,            // 231
    _get_object_ref_type: *mut c_void,                   // 232
}

#[cfg(test)]
mod jni_abi_tests {
    use super::JNINativeInterface;
    use std::ffi::c_void;
    use std::mem::{offset_of, size_of};

    #[test]
    fn jni_vtable_matches_ndk_jni_h_slots() {
        let p = size_of::<*mut c_void>();
        assert_eq!(size_of::<JNINativeInterface>(), 233 * p);
        assert_eq!(offset_of!(JNINativeInterface, new_string_utf), 167 * p);
        assert_eq!(offset_of!(JNINativeInterface, get_string_utf_chars), 169 * p);
        assert_eq!(offset_of!(JNINativeInterface, release_string_utf_chars), 170 * p);
        assert_eq!(offset_of!(JNINativeInterface, get_array_length), 171 * p);
        assert_eq!(offset_of!(JNINativeInterface, new_byte_array), 176 * p);
        assert_eq!(offset_of!(JNINativeInterface, get_byte_array_elements), 184 * p);
        assert_eq!(offset_of!(JNINativeInterface, get_int_array_elements), 187 * p);
        assert_eq!(offset_of!(JNINativeInterface, get_float_array_elements), 189 * p);
        assert_eq!(offset_of!(JNINativeInterface, release_byte_array_elements), 192 * p);
        assert_eq!(offset_of!(JNINativeInterface, release_int_array_elements), 195 * p);
        assert_eq!(offset_of!(JNINativeInterface, release_float_array_elements), 197 * p);
        assert_eq!(offset_of!(JNINativeInterface, set_byte_array_region), 208 * p);
        assert_eq!(offset_of!(JNINativeInterface, get_direct_buffer_address), 230 * p);
    }
}

unsafe fn jstring_to_rust(env: JNIEnv, js: jstring) -> String {
    if js.is_null() {
        return String::new();
    }
    let funcs = &**env;
    let ptr = (funcs.get_string_utf_chars)(env, js, std::ptr::null_mut());
    if ptr.is_null() {
        return String::new();
    }
    let out = CStr::from_ptr(ptr).to_string_lossy().into_owned();
    (funcs.release_string_utf_chars)(env, js, ptr);
    out
}

unsafe fn rust_to_jstring(env: JNIEnv, s: &str) -> jstring {
    let clean = s.replace('\0', "");
    let c = CString::new(clean).unwrap_or_else(|_| CString::new("").unwrap());
    let funcs = &**env;
    (funcs.new_string_utf)(env, c.as_ptr())
}

static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);

fn peq_store() -> &'static Mutex<HashMap<i64, Arc<Mutex<LockFreePeqEngine>>>> {
    static STORE: OnceLock<Mutex<HashMap<i64, Arc<Mutex<LockFreePeqEngine>>>>> = OnceLock::new();
    STORE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn usb_store() -> &'static Mutex<HashMap<i64, Arc<usb_dac::UsbDirectStream>>> {
    static STORE: OnceLock<Mutex<HashMap<i64, Arc<usb_dac::UsbDirectStream>>>> = OnceLock::new();
    STORE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn aaudio_store() -> &'static Mutex<HashMap<i64, Arc<aaudio::AAudioExclusiveStream>>> {
    static STORE: OnceLock<Mutex<HashMap<i64, Arc<aaudio::AAudioExclusiveStream>>>> = OnceLock::new();
    STORE.get_or_init(|| Mutex::new(HashMap::new()))
}

// ── 1. Parametric EQ JNI ─────────────────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqCreate(
    _env: JNIEnv,
    _cls: jobject,
    sample_rate: jint,
    channels: jint,
) -> jlong {
    let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
    let eng = Arc::new(Mutex::new(LockFreePeqEngine::new(
        sample_rate.max(8000) as f32,
        channels.max(1) as usize,
    )));
    if let Ok(mut map) = peq_store().lock() {
        map.insert(id, eng);
    }
    id
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqConfigure(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    sample_rate: jint,
    channels: jint,
) {
    if let Ok(map) = peq_store().lock() {
        if let Some(eng) = map.get(&handle) {
            if let Ok(e) = eng.lock() {
                e.configure(sample_rate.max(8000) as f32, channels.max(1) as usize);
            }
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqSetEnabled(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    enabled: jboolean,
) {
    if let Ok(map) = peq_store().lock() {
        if let Some(eng) = map.get(&handle) {
            if let Ok(e) = eng.lock() {
                e.set_enabled(enabled != 0);
            }
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqUpdateAll(
    env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    preamp_db: jfloat,
    types_arr: jintArray,
    freqs_arr: jfloatArray,
    gains_arr: jfloatArray,
    qs_arr: jfloatArray,
) {
    let eng_opt = peq_store().lock().ok().and_then(|m| m.get(&handle).cloned());
    let Some(eng) = eng_opt else { return };

    unsafe {
        let funcs = &**env;
        let tp = (funcs.get_int_array_elements)(env, types_arr, std::ptr::null_mut());
        let fp = (funcs.get_float_array_elements)(env, freqs_arr, std::ptr::null_mut());
        let gp = (funcs.get_float_array_elements)(env, gains_arr, std::ptr::null_mut());
        let qp = (funcs.get_float_array_elements)(env, qs_arr, std::ptr::null_mut());

        if !tp.is_null() && !fp.is_null() && !gp.is_null() && !qp.is_null() {
            let mut bands = BUILTIN_PRESETS[0].bands;
            let len = (funcs.get_array_length)(env, freqs_arr).clamp(0, NUM_BANDS as i32) as usize;
            for i in 0..len {
                let ft = match *tp.add(i) {
                    0 => FilterType::LowShelf,
                    2 => FilterType::HighShelf,
                    _ => FilterType::Peaking,
                };
                bands[i] = PeqBand {
                    filter_type: ft,
                    freq_hz: *fp.add(i),
                    gain_db: *gp.add(i),
                    q: *qp.add(i),
                };
            }
            if let Ok(e) = eng.lock() {
                e.update_all(preamp_db, &bands);
            }
        }
        if !tp.is_null() { (funcs.release_int_array_elements)(env, types_arr, tp, 2); }
        if !fp.is_null() { (funcs.release_float_array_elements)(env, freqs_arr, fp, 2); }
        if !gp.is_null() { (funcs.release_float_array_elements)(env, gains_arr, gp, 2); }
        if !qp.is_null() { (funcs.release_float_array_elements)(env, qs_arr, qp, 2); }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqProcessFloat(
    env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    samples_arr: jfloatArray,
    sample_count: jint,
) {
    let eng_opt = peq_store().lock().ok().and_then(|m| m.get(&handle).cloned());
    let Some(eng) = eng_opt else { return };
    if sample_count <= 0 { return; }

    unsafe {
        let funcs = &**env;
        let ptr = (funcs.get_float_array_elements)(env, samples_arr, std::ptr::null_mut());
        if !ptr.is_null() {
            let max_len = (funcs.get_array_length)(env, samples_arr).max(0) as usize;
            let count = (sample_count as usize).min(max_len);
            let slice = std::slice::from_raw_parts_mut(ptr, count);
            if let Ok(mut e) = eng.lock() {
                e.process_interleaved(slice);
            }
            (funcs.release_float_array_elements)(env, samples_arr, ptr, 0);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqReset(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) {
    if let Ok(map) = peq_store().lock() {
        if let Some(eng) = map.get(&handle) {
            if let Ok(mut e) = eng.lock() {
                e.reset_states();
            }
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativePeqDestroy(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) {
    if let Ok(mut map) = peq_store().lock() {
        map.remove(&handle);
    }
}

// ── 2. Built-in 29 IEM Presets & AutoEQ .txt JNI ────────────────────────────

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeGetBuiltinPresetsJson(
    env: JNIEnv,
    _cls: jobject,
) -> jstring {
    use std::fmt::Write;
    let mut json = String::with_capacity(16_384);
    json.push('[');
    for (idx, p) in BUILTIN_PRESETS.iter().enumerate() {
        if idx > 0 { json.push(','); }
        let _ = write!(
            json,
            "{{\"id\":\"{}\",\"brand\":\"{}\",\"name\":\"{}\",\"preampDb\":{:.2},\"bands\":[",
            p.id,
            p.brand.replace('"', "\\\""),
            p.name.replace('"', "\\\""),
            p.preamp_db
        );
        for (bi, band) in p.bands.iter().enumerate() {
            if bi > 0 { json.push(','); }
            let t = match band.filter_type {
                FilterType::LowShelf => 0,
                FilterType::Peaking => 1,
                FilterType::HighShelf => 2,
            };
            let _ = write!(
                json,
                "{{\"type\":{},\"freqHz\":{:.2},\"gainDb\":{:.2},\"q\":{:.3}}}",
                t, band.freq_hz, band.gain_db, band.q
            );
        }
        json.push_str("]}");
    }
    json.push(']');
    unsafe { rust_to_jstring(env, &json) }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeParseAutoEqTxt(
    env: JNIEnv,
    _cls: jobject,
    raw_txt: jstring,
) -> jstring {
    use std::fmt::Write;
    let txt = unsafe { jstring_to_rust(env, raw_txt) };
    let json = match parse_autoeq_txt(&txt) {
        Ok(parsed) => {
            let mut s = format!("{{\"ok\":true,\"preampDb\":{:.2},\"bands\":[", parsed.preamp_db);
            for (i, band) in parsed.bands.iter().enumerate() {
                if i > 0 { s.push(','); }
                let t = match band.filter_type {
                    FilterType::LowShelf => 0,
                    FilterType::Peaking => 1,
                    FilterType::HighShelf => 2,
                };
                let _ = write!(s, "{{\"type\":{},\"freqHz\":{:.2},\"gainDb\":{:.2},\"q\":{:.3}}}", t, band.freq_hz, band.gain_db, band.q);
            }
            s.push_str("]}");
            s
        }
        Err(err) => format!("{{\"ok\":false,\"error\":\"{}\"}}", err.replace('"', "'")),
    };
    unsafe { rust_to_jstring(env, &json) }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeExportAutoEqTxt(
    env: JNIEnv,
    _cls: jobject,
    name_js: jstring,
    preamp_db: jfloat,
    types_arr: jintArray,
    freqs_arr: jfloatArray,
    gains_arr: jfloatArray,
    qs_arr: jfloatArray,
) -> jstring {
    let name = unsafe { jstring_to_rust(env, name_js) };
    let mut bands = BUILTIN_PRESETS[0].bands;
    unsafe {
        let funcs = &**env;
        let tp = (funcs.get_int_array_elements)(env, types_arr, std::ptr::null_mut());
        let fp = (funcs.get_float_array_elements)(env, freqs_arr, std::ptr::null_mut());
        let gp = (funcs.get_float_array_elements)(env, gains_arr, std::ptr::null_mut());
        let qp = (funcs.get_float_array_elements)(env, qs_arr, std::ptr::null_mut());
        if !tp.is_null() && !fp.is_null() && !gp.is_null() && !qp.is_null() {
            let len = (funcs.get_array_length)(env, freqs_arr).clamp(0, NUM_BANDS as i32) as usize;
            for i in 0..len {
                bands[i] = PeqBand {
                    filter_type: match *tp.add(i) {
                        0 => FilterType::LowShelf,
                        2 => FilterType::HighShelf,
                        _ => FilterType::Peaking,
                    },
                    freq_hz: *fp.add(i),
                    gain_db: *gp.add(i),
                    q: *qp.add(i),
                };
            }
        }
        if !tp.is_null() { (funcs.release_int_array_elements)(env, types_arr, tp, 2); }
        if !fp.is_null() { (funcs.release_float_array_elements)(env, freqs_arr, fp, 2); }
        if !gp.is_null() { (funcs.release_float_array_elements)(env, gains_arr, gp, 2); }
        if !qp.is_null() { (funcs.release_float_array_elements)(env, qs_arr, qp, 2); }
    }
    let out = export_autoeq_txt(&name, preamp_db, &bands);
    unsafe { rust_to_jstring(env, &out) }
}

// ── 3. Direct USB FD Transport JNI ───────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbOpen(
    env: JNIEnv,
    _cls: jobject,
    fd: jint,
    candidates_arr: jintArray,
) -> jlong {
    let mut raw = Vec::new();
    unsafe {
        let funcs = &**env;
        let ptr = (funcs.get_int_array_elements)(env, candidates_arr, std::ptr::null_mut());
        if !ptr.is_null() {
            let len = (funcs.get_array_length)(env, candidates_arr).max(0) as usize;
            raw.extend_from_slice(std::slice::from_raw_parts(ptr, len));
            (funcs.release_int_array_elements)(env, candidates_arr, ptr, 2);
        }
    }
    match usb_dac::UsbDirectStream::open(fd, &raw) {
        Ok(stream) => {
            let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
            if let Ok(mut map) = usb_store().lock() {
                map.insert(id, Arc::new(stream));
            }
            id
        }
        Err(_) => 0,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbChosen(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) -> jint {
    usb_store().lock().ok()
        .and_then(|m| m.get(&handle).map(|s| s.chosen_index as i32))
        .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbCapacity(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) -> jint {
    usb_store().lock().ok()
        .and_then(|m| m.get(&handle).map(|s| s.capacity_frames as i32))
        .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbWrite(
    env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    buffer: jobject,
    offset: jint,
    count: jint,
) -> jint {
    let stream = usb_store().lock().ok().and_then(|m| m.get(&handle).cloned());
    let Some(s) = stream else { return -1 };
    if count <= 0 { return 0; }
    unsafe {
        let funcs = &**env;
        let base = (funcs.get_direct_buffer_address)(env, buffer) as *const u8;
        if base.is_null() { return -1; }
        let slice = std::slice::from_raw_parts(base.add(offset.max(0) as usize), count as usize);
        s.write(slice).map(|n| n as i32).unwrap_or(-1)
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbSetPlaying(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    playing: jboolean,
) {
    if let Ok(map) = usb_store().lock() {
        if let Some(s) = map.get(&handle) {
            s.set_playing(playing != 0);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbFlush(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) {
    if let Ok(map) = usb_store().lock() {
        if let Some(s) = map.get(&handle) {
            s.flush();
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbFrames(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) -> jlong {
    usb_store().lock().ok()
        .and_then(|m| m.get(&handle).map(|s| s.frames_played() as i64))
        .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbControl(
    env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    input: jboolean,
    request: jint,
    value: jint,
    index: jint,
    data_arr: jbyteArray,
) -> jbyteArray {
    let stream = usb_store().lock().ok().and_then(|m| m.get(&handle).cloned());
    unsafe {
        let funcs = &**env;
        let len = (funcs.get_array_length)(env, data_arr).max(0) as usize;
        let mut buf = vec![0u8; len];
        if !data_arr.is_null() && len > 0 {
            let ptr = (funcs.get_byte_array_elements)(env, data_arr, std::ptr::null_mut());
            if !ptr.is_null() {
                std::ptr::copy_nonoverlapping(ptr as *const u8, buf.as_mut_ptr(), len);
                (funcs.release_byte_array_elements)(env, data_arr, ptr, 2);
            }
        }
        if let Some(s) = stream {
            let _ = s.control_transfer(input != 0, request as u8, value as u16, index as u16, &mut buf);
        }
        let out = (funcs.new_byte_array)(env, len as i32);
        if !out.is_null() && len > 0 {
            (funcs.set_byte_array_region)(env, out, 0, len as i32, buf.as_ptr() as *const i8);
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeUsbClose(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) {
    if let Ok(mut map) = usb_store().lock() {
        map.remove(&handle);
    }
}

// ── 4. AAudio Exclusive Fallback JNI ─────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioOpen(
    _env: JNIEnv,
    _cls: jobject,
    rate: jint,
    channels: jint,
    precision_bits: jint,
    device_id: jint,
) -> jlong {
    match aaudio::AAudioExclusiveStream::open(rate, channels, precision_bits, device_id) {
        Ok(s) => {
            let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
            if let Ok(mut map) = aaudio_store().lock() {
                map.insert(id, Arc::new(s));
            }
            id
        }
        Err(_) => 0,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioWrite(
    env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    buffer: jobject,
    offset: jint,
    count: jint,
) -> jint {
    let stream = aaudio_store().lock().ok().and_then(|m| m.get(&handle).cloned());
    let Some(s) = stream else { return -1 };
    if count <= 0 { return 0; }
    unsafe {
        let funcs = &**env;
        let base = (funcs.get_direct_buffer_address)(env, buffer) as *const u8;
        if base.is_null() { return -1; }
        let slice = std::slice::from_raw_parts(base.add(offset.max(0) as usize), count as usize);
        s.write_bytes(slice, 100_000_000).map(|n| n as i32).unwrap_or(-1)
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioOutputBits(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) -> jint {
    aaudio_store().lock().ok().and_then(|m| m.get(&handle).map(|s| s.output_bits())).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioSetPlaying(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
    playing: jboolean,
) {
    if let Ok(map) = aaudio_store().lock() {
        if let Some(s) = map.get(&handle) {
            s.set_playing(playing != 0);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioFlush(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) {
    if let Ok(map) = aaudio_store().lock() {
        if let Some(s) = map.get(&handle) {
            s.flush();
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioFrames(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) -> jlong {
    aaudio_store().lock().ok().and_then(|m| m.get(&handle).map(|s| s.frames_played())).unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_orca_music_core_audio_rust_OrcaRustAudio_nativeAAudioClose(
    _env: JNIEnv,
    _cls: jobject,
    handle: jlong,
) {
    if let Ok(mut map) = aaudio_store().lock() {
        map.remove(&handle);
    }
}
