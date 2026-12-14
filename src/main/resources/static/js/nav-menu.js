// Closes the header's account menu (a <details>, see fragments/nav.html) on a click outside it or on Escape.
(() => {
    const menu = document.getElementById('nav-account');
    if (!menu) return;
    document.addEventListener('click', (e) => {
        if (menu.open && !menu.contains(e.target)) menu.open = false;
    });
    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape' && menu.open) {
            menu.open = false;
            menu.querySelector('summary').focus();
        }
    });
})();
