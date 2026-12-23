fn main() {
    println!("cargo:rerun-if-env-changed=GOOSEIFY_MSA_CLIENT_ID");
    println!("cargo:rerun-if-env-changed=GOOSEIFY_UPDATE_PUBLIC_KEY");
    println!("cargo:rerun-if-env-changed=GOOSEIFY_UPDATE_SOURCE");
    tauri_build::build()
}
