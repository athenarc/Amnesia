/*!
 * Amnesia wizards
 * Copyright IMSI, Athena Research Center.
 *
 * Makes a wizard of a form whose content is, for each step, a title (h1) and its fields (fieldset).
 * A step is left forwards only when all its shown fields with the class "required" have a value.
 * Plain JavaScript: needs js/amnesia.js and no library. The look is in css/amnesia.css.
 *
 *   wizard('#form', {
 *     entered(step)   a step (0, 1, ...) was opened, not called for the first one at the start
 *     finishing()     false stops Finish
 *     finished()      without it there is no Finish button
 *     canceled()
 *   });
 */
(function () {
  'use strict';

  const REQUIRED = 'This field is required.';

  const isShown = (element) => element.getClientRects().length > 0;

  /** Shows or removes the message of a field that has no value. */
  function check(field) {
    const ok = field.value !== '';
    const id = `${field.id}-error`;
    document.getElementById(id)?.remove();
    field.classList.toggle('error', !ok);
    if (ok) {
      field.removeAttribute('aria-invalid');
      field.removeAttribute('aria-describedby');
    } else {
      field.before(make('label', { id, className: 'error', htmlFor: field.id }, REQUIRED));
      field.setAttribute('aria-invalid', 'true');
      field.setAttribute('aria-describedby', id);
    }
    return ok;
  }

  window.wizard = function (selector, { entered, finishing, finished, canceled }) {
    const form = document.querySelector(selector);
    const titles = [...form.querySelectorAll(':scope > h1')];
    const bodies = [...form.querySelectorAll(':scope > fieldset')];
    let current = 0;

    const link = (name, text) => make('li', {}, make('a', { href: `#${name}`, textContent: text }));
    const tabs = titles.map((title, i) => link(`step-${i}`, `${i + 1}. ${title.textContent}`));
    const actions = Object.fromEntries([['previous', 'Previous'], ['next', 'Next'], ['finish', 'Finish'], ['cancel', 'Cancel']]
      .map(([name, text]) => [name, link(name, text)]));
    if (!finished) {
      delete actions.finish;
    }

    titles.forEach((title) => title.classList.add('title'));
    bodies.forEach((body) => body.classList.add('body'));
    const content = make('div', { className: 'content clearfix' });
    content.append(...form.childNodes);
    form.classList.add('wizard', 'clearfix');
    form.append(
      make('div', { className: 'steps clearfix' }, make('ul', {}, ...tabs)),
      content,
      make('div', { className: 'actions clearfix' }, make('ul', {}, ...Object.values(actions))));

    const isReached = (i) => !tabs[i].classList.contains('disabled');

    function enable(item, enabled) {
      item.classList.toggle('disabled', !enabled);
      item.firstElementChild.setAttribute('aria-disabled', String(!enabled));
    }

    function show(step) {
      tabs.forEach((tab, i) => {
        tab.classList.toggle('current', i === step);
        if (i === step) {
          tab.firstElementChild.setAttribute('aria-current', 'step');
        } else {
          tab.firstElementChild.removeAttribute('aria-current');
        }
      });
      bodies.forEach((body, i) => { body.hidden = i !== step; });
      tabs[step].classList.remove('done');
      enable(tabs[step], true);
      enable(actions.previous, step > 0);
      actions.next.hidden = step === bodies.length - 1;
      if (actions.finish) {
        actions.finish.hidden = step < bodies.length - 1;
      }
      current = step;
    }

    /** All the fields are checked, so that every message is shown; the first one without a value gets the focus. */
    function isComplete() {
      const empty = [...bodies[current].querySelectorAll('.required')].filter(isShown).filter((field) => !check(field));
      empty[0]?.focus();
      return empty.length === 0;
    }

    function go(step) {
      if (step < 0 || step >= bodies.length || step === current) {
        return;
      }
      if (step > current && !isComplete()) {
        tabs[current].classList.add('error');
        return;
      }
      tabs[current].classList.remove('error');
      tabs[current].classList.add('done');
      show(step);
      tabs[step].firstElementChild.focus();
      if (entered) {
        entered(step);
      }
    }

    function finish() {
      const ok = isComplete() && (!finishing || finishing() !== false);
      tabs[current].classList.toggle('error', !ok);
      if (ok) {
        finished();
      }
    }

    tabs.forEach((tab, i) => {
      enable(tab, false);
      tab.addEventListener('click', (e) => {
        e.preventDefault();
        if (isReached(i)) {
          go(i);
        }
      });
    });
    Object.entries({ previous: () => go(current - 1), next: () => go(current + 1), finish, cancel: canceled }).forEach(([name, act]) => {
      actions[name]?.addEventListener('click', (e) => {
        e.preventDefault();
        act();
      });
    });

    // The form is never sent by the browser: it would write its fields (the token) in the address.
    form.addEventListener('submit', (e) => e.preventDefault());
    const isField = (element) => element.matches('input, select, textarea, button');
    form.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' && e.target.matches('input')) {
        e.preventDefault();
        go(current + 1);
      } else if (e.key === 'ArrowRight' && !isField(e.target)) {
        go(current + 1);
      } else if (e.key === 'ArrowLeft' && !isField(e.target)) {
        go(current - 1);
      }
    });
    form.addEventListener('input', (e) => {
      if (e.target.matches('.required.error')) {
        check(e.target);
      }
    });

    show(0);
  };
})();
