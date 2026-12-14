// Drives every Save button on the page (templates/fragments/save-button.html). Each button saves or unsaves its own
// data-charity-id and shows any error in the span right after it.
document.querySelectorAll('button.save-charity').forEach((button) => {
    const status = button.nextElementSibling;
    const render = (saved) => {
        button.setAttribute('aria-pressed', String(saved));
        button.textContent = saved ? '★ Saved' : '☆ Save';
    };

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
            render(saving);
        } catch (e) {
            status.textContent = 'Something went wrong, please try again';
        } finally {
            button.disabled = false;
            button.removeAttribute('aria-busy');
        }
    });
});
