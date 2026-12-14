// Drives every Save button on the page (templates/fragments/save-button.html). Each button saves or unsaves its own
// data-charity-id and shows any error in the span right after it.
// After a save or unsave it dispatches a 'saved-charity-change' event on document, with { charityId, saved }. Every
// Save button for that charity follows the event, and the page can listen too (the home page's saved charities
// reload, and their own "★ Saved" button dispatches it when it unsaves a charity).
const SAVED_CHARITY_CHANGE = 'saved-charity-change';

document.addEventListener(SAVED_CHARITY_CHANGE, (event) => {
    const { charityId, saved } = event.detail;
    document.querySelectorAll(`button.save-charity[data-charity-id="${charityId}"]`).forEach((button) => {
        button.setAttribute('aria-pressed', String(saved));
        button.textContent = saved ? '★ Saved' : '☆ Save';
    });
});

document.querySelectorAll('button.save-charity').forEach((button) => {
    const status = button.nextElementSibling;

    button.addEventListener('click', async () => {
        const saving = button.getAttribute('aria-pressed') !== 'true';
        button.disabled = true;
        button.setAttribute('aria-busy', 'true');
        status.textContent = '';
        try {
            const res = await fetch(`/api/users/me/saved-charities/${button.dataset.charityId}`, {
                method: saving ? 'PUT' : 'DELETE',
                redirect: 'manual', // a redirect here means the session has expired
            });
            if (res.type === 'opaqueredirect') {
                location.reload();
                return;
            }
            if (!res.ok) throw new Error(String(res.status));
            document.dispatchEvent(new CustomEvent(SAVED_CHARITY_CHANGE,
                { detail: { charityId: Number(button.dataset.charityId), saved: saving } }));
        } catch (e) {
            status.textContent = 'Something went wrong, please try again';
        } finally {
            button.disabled = false;
            button.removeAttribute('aria-busy');
        }
    });
});
