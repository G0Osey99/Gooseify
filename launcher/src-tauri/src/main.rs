#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    if let Err(error) = gooseify_launcher::run() {
        eprintln!("Gooseify couldn't start: {error}");
        std::process::exit(1);
    }
}
