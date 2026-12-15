// First-login screens (index.html #onboarding, welcome.html): each question arrives and leaves as one sequence.
// Entering: the question rises out of a mask, the hint follows, then the options drop in one after another.
// Leaving: everything slides away in the direction of travel. See static/css/onboarding.css (.setup-step).
window.setupFlow = (() => {
    const reduced = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
    const LEAVE_MS = 380;

    // dir: 1 moving forward, -1 going back
    function enter(step, dir = 1) {
        step.style.setProperty('--dir', dir);
        step.querySelectorAll('.pref-options > label, .type-choice').forEach((option, i) =>
            option.style.setProperty('--i', Math.min(i, 16)));
        step.classList.remove('is-leaving', 'is-entering');
        void step.offsetWidth; // restart the animations
        step.classList.add('is-entering');
    }

    // Resolves once the step has gone, so the caller can swap in the next one (or leave the page)
    function leave(step, dir = 1) {
        step.style.setProperty('--dir', dir);
        step.classList.remove('is-entering');
        step.classList.add('is-leaving');
        return new Promise(resolve => setTimeout(resolve, reduced() ? 0 : LEAVE_MS));
    }

    return { enter, leave };
})();
