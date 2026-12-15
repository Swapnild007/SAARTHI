"use strict";
(()=>{
 const label=$("offlineStatus");
 function availability(){health()}
 window.addEventListener("online",availability);window.addEventListener("offline",availability);
 if(!("serviceWorker" in navigator)||!window.isSecureContext){label.textContent="Offline reload is unavailable in this browser. Local search still works while the app is open.";return}
 navigator.serviceWorker.register("/sw.js",{scope:"/",updateViaCache:"none"}).then(async()=>{
  const reg=await navigator.serviceWorker.ready;
  const cache=await caches.open("saarthi-offline-shell-v4");
  if(!await cache.match("/"))throw Error("Offline cache unavailable");
  label.textContent="Offline app cache prepared. You can reopen this same address without internet, subject to browser storage retention.";
  document.documentElement.dataset.offlineReady="true";
 }).catch(()=>{label.textContent="Offline app cache could not be prepared. Keep the application open for local retrieval."});
})();
