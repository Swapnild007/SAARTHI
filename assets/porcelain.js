"use strict";
(()=>{
const key="saarthi.appearance.v1",root=document.documentElement,button=document.getElementById("themeToggle");
let appearance="light";try{if(localStorage.getItem(key)==="dark")appearance="dark"}catch{}
function apply(){root.dataset.appearance=appearance;const dark=appearance==="dark";button.setAttribute("aria-label",dark?"Switch to light appearance":"Switch to dark appearance");button.setAttribute("aria-pressed",String(dark));button.querySelector("path").setAttribute("d",dark?"M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10":"M20.5 15.3A9 9 0 0 1 8.7 3.5 9 9 0 1 0 20.5 15.3Z");document.querySelector('meta[name="theme-color"]').content=dark?"#15191C":"#F5F6F7"}
button.addEventListener("click",()=>{appearance=appearance==="dark"?"light":"dark";try{localStorage.setItem(key,appearance)}catch{}apply()});apply();
})();