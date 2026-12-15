// Small helpers shared by the pages' scripts (home page, Pies page). Load before the page's own script.
// They are globals, like /js/pie-chart.js's.

const $ = (id) => document.getElementById(id);
const show = (id, visible = true) => $(id).classList.toggle('hidden', !visible);
const fmt = (n) => (n ?? 0).toLocaleString();
// Money is kept in pence and shown in pounds, e.g. 1250 -> "£12.50"
const gbp = (pence) => ((pence ?? 0) / 100).toLocaleString('en-GB', { style: 'currency', currency: 'GBP' });
// What the user typed in pounds, as whole pence (the inputs' step="0.01" stops fractions of a penny)
const toPence = (pounds) => Math.round(Number(pounds) * 100);

async function api(method, url, body) {
    const res = await fetch(url, {
        method,
        headers: body ? { 'Content-Type': 'application/json' } : {},
        body: body ? JSON.stringify(body) : undefined,
        redirect: 'manual', // a redirect here means the session has expired
    });
    if (res.type === 'opaqueredirect') {
        location.reload();
        throw { status: 302 };
    }
    const text = await res.text();
    const data = text ? JSON.parse(text) : null;
    if (!res.ok) throw { status: res.status, data };
    return data;
}

function toast(message, ok = true) {
    const t = $('toast');
    t.textContent = message;
    t.classList.remove('hidden', 'bg-emerald-600', 'bg-red-600');
    t.classList.add(ok ? 'bg-emerald-600' : 'bg-red-600');
    clearTimeout(t._timer);
    t._timer = setTimeout(() => t.classList.add('hidden'), 2500);
}

const errorText = (e, conflict = 'That name is already taken') => ({
    400: 'Please check what you entered',
    404: 'That charity no longer exists',
    409: conflict,
})[e.status] || 'Something went wrong, please try again';

// Wraps an amount input with a fixed "£" inside its left edge, like the top-up box above
function poundsField(input, wrapperClass = '') {
    const wrapper = document.createElement('div');
    wrapper.className = `relative ${wrapperClass}`;
    const symbol = document.createElement('span');
    symbol.setAttribute('aria-hidden', 'true');
    symbol.className = 'pointer-events-none absolute inset-y-0 left-3 flex items-center text-sm text-stone-500';
    symbol.textContent = '£';
    input.classList.add('pl-7');
    wrapper.append(symbol, input);
    return wrapper;
}

// Opens the profile page's new schedule form with this charity or pie already picked
function scheduleLink(target, name, extraClass = '') {
    const link = document.createElement('a');
    link.href = `/profile?schedule=${encodeURIComponent(target)}#schedules`;
    link.className = `text-sm text-emerald-700 hover:text-emerald-900 ${extraClass}`;
    link.textContent = 'Schedule';
    link.setAttribute('aria-label', `Schedule regular donations to ${name}`);
    return link;
}
