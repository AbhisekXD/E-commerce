export async function signOut() {
  await fetch("/logout", { method: "POST", redirect: "manual" });
  window.location.assign("/");
}
