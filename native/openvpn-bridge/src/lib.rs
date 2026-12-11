use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr;

fn java_string(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(value) => value.into_raw(),
        Err(_) => ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lucivpn_app_OpenVpnNative_coreStatus(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let diagnostic = openvpn_connect::crypto_self_test();
        if diagnostic.is_empty() {
            format!(
                "Moteur OpenVPN 3 chargé\nPlateforme : {}\nAuto-test cryptographique : réussi",
                openvpn_connect::platform()
            )
        } else {
            format!(
                "Moteur OpenVPN 3 chargé\nPlateforme : {}\nDiagnostic cryptographique : {}",
                openvpn_connect::platform(),
                diagnostic
            )
        }
    }))
    .unwrap_or_else(|_| "Échec interne du moteur OpenVPN 3.".to_owned());

    java_string(&mut env, result)
}
