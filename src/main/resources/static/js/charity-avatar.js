// Charity logos in the charity avatars (fragments/charity-avatar.html, and charityAvatar() in index.html), marked
// data-charity-logo. A logo is looked for in the background the first time it's asked for, so the first request
// often 404s. When one fails to load, it's hidden (the initials show through) and tried again after 5 seconds, then
// 15 seconds after that; if it loads it shows, and after a third failure it's removed. Charities with no logo
// (a stored NONE/FAILED) get an hour-long cached 404, so their retries never reach the server.
//
// Load in <head> without defer: load and error events don't bubble, so one capturing listener on document handles
// every logo, including ones added later by JavaScript, and it has to be listening before any logo can fail.
(function () {
    const RETRY_DELAYS_MS = [5000, 15000];

    function isCharityLogo(target) {
        return target instanceof HTMLImageElement && target.hasAttribute('data-charity-logo');
    }

    document.addEventListener('error', (event) => {
        const logo = event.target;
        if (!isCharityLogo(logo)) {
            return;
        }
        const retries = Number(logo.dataset.retries || 0);
        if (retries >= RETRY_DELAYS_MS.length) {
            logo.remove();
            return;
        }
        // visibility, not display: a lazy image that isn't displayed is never loaded, so it couldn't retry
        logo.style.visibility = 'hidden';
        logo.dataset.retries = String(retries + 1);
        // Setting src again (even to the same address) loads the image again
        setTimeout(() => { logo.src = logo.src; }, RETRY_DELAYS_MS[retries]);
    }, true);

    document.addEventListener('load', (event) => {
        if (isCharityLogo(event.target)) {
            event.target.style.visibility = '';
        }
    }, true);
})();
