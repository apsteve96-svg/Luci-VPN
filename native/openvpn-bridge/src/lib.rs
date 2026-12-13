use jni::objects::{GlobalRef, JClass, JObject, JString, JValue};
use jni::sys::jstring;
use jni::{JNIEnv, JavaVM};
use openvpn_connect::{Client, Config, Credentials, DnsOptions, Event, EventHandler, TunBuilder};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr;
use std::sync::{Mutex, OnceLock};

static ACTIVE_CLIENT: OnceLock<Mutex<Option<Client>>> = OnceLock::new();

fn active_client() -> &'static Mutex<Option<Client>> {
    ACTIVE_CLIENT.get_or_init(|| Mutex::new(None))
}

fn java_string(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(value) => value.into_raw(),
        Err(_) => ptr::null_mut(),
    }
}

struct AndroidCallbacks {
    vm: JavaVM,
    service: GlobalRef,
}

impl AndroidCallbacks {
    fn with_env<T>(&self, f: impl FnOnce(&mut JNIEnv) -> jni::errors::Result<T>) -> Option<T> {
        let mut env = self.vm.attach_current_thread().ok()?;
        f(&mut env).ok()
    }

    fn call_bool(&self, name: &str, signature: &str, args: &[JValue<'_, '_>]) -> bool {
        self.with_env(|env| env.call_method(self.service.as_obj(), name, signature, args)?.z())
            .unwrap_or(false)
    }

    fn call_bool0(&self, name: &str) -> bool {
        self.call_bool(name, "()Z", &[])
    }

    fn call_string_bool(&self, name: &str, value: &str, flag: bool) -> bool {
        self.with_env(|env| {
            let value = env.new_string(value)?;
            env.call_method(
                self.service.as_obj(), name, "(Ljava/lang/String;Z)Z",
                &[JValue::Object(&JObject::from(value)), JValue::Bool(flag as u8)],
            )?.z()
        }).unwrap_or(false)
    }

    fn call_string(&self, name: &str, value: &str) -> bool {
        self.with_env(|env| {
            let value = env.new_string(value)?;
            env.call_method(
                self.service.as_obj(), name, "(Ljava/lang/String;)Z",
                &[JValue::Object(&JObject::from(value))],
            )?.z()
        }).unwrap_or(false)
    }

    fn call_int(&self, name: &str, value: i32) -> bool {
        self.with_env(|env| env.call_method(
            self.service.as_obj(), name, "(I)Z", &[JValue::Int(value)]
        )?.z()).unwrap_or(false)
    }

    fn call_int_bool(&self, name: &str, value: i32, flag: bool) -> bool {
        self.with_env(|env| env.call_method(
            self.service.as_obj(), name, "(IZ)Z",
            &[JValue::Int(value), JValue::Bool(flag as u8)]
        )?.z()).unwrap_or(false)
    }

    fn call_string_int_string_bool_bool(
        &self, name: &str, address: &str, prefix: i32, gateway: &str, ipv6: bool, net30: bool
    ) -> bool {
        self.with_env(|env| {
            let address = env.new_string(address)?;
            let gateway = env.new_string(gateway)?;
            env.call_method(
                self.service.as_obj(), name,
                "(Ljava/lang/String;ILjava/lang/String;ZZ)Z",
                &[
                    JValue::Object(&JObject::from(address)), JValue::Int(prefix),
                    JValue::Object(&JObject::from(gateway)),
                    JValue::Bool(ipv6 as u8), JValue::Bool(net30 as u8)
                ],
            )?.z()
        }).unwrap_or(false)
    }

    fn call_string_int_int_bool(&self, name: &str, address: &str, prefix: i32, metric: i32, ipv6: bool) -> bool {
        self.with_env(|env| {
            let address = env.new_string(address)?;
            env.call_method(
                self.service.as_obj(), name, "(Ljava/lang/String;IIZ)Z",
                &[
                    JValue::Object(&JObject::from(address)), JValue::Int(prefix),
                    JValue::Int(metric), JValue::Bool(ipv6 as u8)
                ],
            )?.z()
        }).unwrap_or(false)
    }

    fn call_bool_bool_int(&self, name: &str, a: bool, b: bool, value: i32) -> bool {
        self.with_env(|env| env.call_method(
            self.service.as_obj(), name, "(ZZI)Z",
            &[JValue::Bool(a as u8), JValue::Bool(b as u8), JValue::Int(value)]
        )?.z()).unwrap_or(false)
    }

    fn establish(&self) -> i32 {
        self.with_env(|env| env.call_method(self.service.as_obj(), "nativeEstablish", "()I", &[])?.i())
            .unwrap_or(-1)
    }

    fn protect(&self, fd: i32) -> bool {
        self.call_int("nativeProtect", fd)
    }

    fn teardown(&self, disconnect: bool) {
        let _ = self.with_env(|env| {
            env.call_method(
                self.service.as_obj(), "nativeTeardown", "(Z)V",
                &[JValue::Bool(disconnect as u8)]
            ).map(|_| ())
        });
    }
}

impl TunBuilder for AndroidCallbacks {
    fn new_tunnel(&self) -> bool { self.call_bool0("nativeNewTunnel") }
    fn set_layer(&self, layer: i32) -> bool { layer == 3 && self.call_int("nativeSetLayer", layer) }
    fn set_remote_address(&self, address: &str, ipv6: bool) -> bool {
        self.call_string_bool("nativeSetRemoteAddress", address, ipv6)
    }
    fn add_address(&self, address: &str, prefix: i32, gateway: &str, ipv6: bool, net30: bool) -> bool {
        self.call_string_int_string_bool_bool("nativeAddAddress", address, prefix, gateway, ipv6, net30)
    }
    fn reroute_gateway(&self, ipv4: bool, ipv6: bool, flags: u32) -> bool {
        self.call_bool_bool_int("nativeRerouteGateway", ipv4, ipv6, flags as i32)
    }
    fn add_route(&self, address: &str, prefix: i32, metric: i32, ipv6: bool) -> bool {
        self.call_string_int_int_bool("nativeAddRoute", address, prefix, metric, ipv6)
    }
    fn exclude_route(&self, address: &str, prefix: i32, metric: i32, ipv6: bool) -> bool {
        self.call_string_int_int_bool("nativeExcludeRoute", address, prefix, metric, ipv6)
    }
    fn set_dns_options(&self, dns: &DnsOptions) -> bool {
        for server in &dns.servers {
            for address in &server.addresses {
                if !self.call_string("nativeSetDnsServer", &address.address) { return false; }
            }
        }
        true
    }
    fn set_mtu(&self, mtu: i32) -> bool { self.call_int("nativeSetMtu", mtu) }
    fn set_session_name(&self, name: &str) -> bool { self.call_string("nativeSetSessionName", name) }
    fn set_allow_family(&self, family: i32, allow: bool) -> bool {
        self.call_int_bool("nativeSetAllowFamily", family, allow)
    }
    fn set_allow_local_dns(&self, allow: bool) -> bool {
        self.with_env(|env| env.call_method(self.service.as_obj(), "nativeSetAllowLocalDns", "(Z)Z", &[JValue::Bool(allow as u8)])?.z()).unwrap_or(false)
    }
    fn establish(&self) -> i32 { AndroidCallbacks::establish(self) }
    fn teardown(&self, disconnect: bool) { AndroidCallbacks::teardown(self, disconnect) }
}

impl EventHandler for AndroidCallbacks {
    fn socket_protect(&self, socket: isize, _remote: &str, _ipv6: bool) -> bool {
        self.protect(socket as i32)
    }
    fn event(&self, event: Event) {
        let _ = self.with_env(|env| {
            let name = env.new_string(event.name)?;
            env.call_method(
                self.service.as_obj(), "nativeOnOpenVpnEvent", "(Ljava/lang/String;)V",
                &[JValue::Object(&JObject::from(name))]
            )?;
            Ok(())
        });
    }
    fn tun_builder(&self) -> Option<&dyn TunBuilder> { Some(self) }
}

#[no_mangle]
pub extern "system" fn Java_com_lucivpn_app_OpenVpnNative_coreStatus(
    mut env: JNIEnv, _class: JClass,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let diagnostic = openvpn_connect::crypto_self_test();
        if diagnostic.is_empty() {
            format!("Moteur OpenVPN 3 chargé\nPlateforme : {}\nAuto-test cryptographique : réussi",
                openvpn_connect::platform())
        } else {
            format!("Moteur OpenVPN 3 chargé\nPlateforme : {}\nDiagnostic cryptographique : {}",
                openvpn_connect::platform(), diagnostic)
        }
    })).unwrap_or_else(|_| "Échec interne du moteur OpenVPN 3.".to_owned());
    java_string(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_lucivpn_app_OpenVpnNative_runOpenVpn(
    mut env: JNIEnv, _class: JClass, service: JObject, profile: JString, use_vpngate_credentials: jni::sys::jboolean,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<String, String> {
        let profile: String = env.get_string(&profile).map_err(|e| e.to_string())?.into();
        if profile.trim().is_empty() { return Err("Le profil OpenVPN est vide.".into()); }
        let vm = env.get_java_vm().map_err(|e| e.to_string())?;
        let service = env.new_global_ref(service).map_err(|e| e.to_string())?;
        let callbacks = AndroidCallbacks { vm, service };
        let client = Client::new(callbacks).map_err(|e| format!("Initialisation OpenVPN impossible : {e}"))?;
        let evaluation = client.evaluate(&Config::new(profile).with_gui_version("Luci-VPN Android"))
            .map_err(|e| format!("Profil OpenVPN refusé : {e}"))?;
        if !evaluation.autologin {
            if use_vpngate_credentials != 0 {
                client.provide_credentials(&Credentials::new("vpn", "vpn"))
                    .map_err(|e| format!("Impossible de fournir les identifiants publics VPN Gate : {e}"))?;
            } else {
                return Err("Ce profil exige des identifiants. Les profils personnels nécessitant un compte ne sont pas encore pris en charge ; aucun mot de passe n'a été inventé ni enregistré.".into());
            }
        }
        {
            let mut active = active_client().lock().unwrap_or_else(std::sync::PoisonError::into_inner);
            *active = Some(client.clone());
        }
        let connected = client.connect();
        {
            let mut active = active_client().lock().unwrap_or_else(std::sync::PoisonError::into_inner);
            *active = None;
        }
        match connected {
            Ok(status) => Ok(format!("SESSION_ENDED: {} — {}", status.status, status.message)),
            Err(error) => Err(format!("ERROR: Connexion OpenVPN échouée : {error}")),
        }
    })).unwrap_or_else(|_| Err("ERROR: Erreur interne du moteur OpenVPN 3.".into()));
    let message = match result {\n        Ok(message) => message,\n        Err(error) if error.starts_with("ERROR:") => error,\n        Err(error) => format!("ERROR: {error}"),\n    };
    java_string(&mut env, message)
}

#[no_mangle]
pub extern "system" fn Java_com_lucivpn_app_OpenVpnNative_stopOpenVpn(
    _env: JNIEnv, _class: JClass,
) {
    let client = active_client().lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner).clone();
    if let Some(client) = client { client.stop(); }
}
