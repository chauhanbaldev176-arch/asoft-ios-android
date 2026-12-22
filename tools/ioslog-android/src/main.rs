//! The app's reader of iOS 27's own log: OneiOS's `oneios-tool ioslog` alone, as one program. The app starts it from its
//! native library folder (libioslog.so) with the arguments `oneios-tool ioslog` takes: show, boots, save. It opens the Data
//! store (data.img) read-only and never writes it.

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    std::process::exit(oneios_ioslog::run(&args));
}
