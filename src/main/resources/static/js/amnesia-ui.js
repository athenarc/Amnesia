/*!
 * Amnesia user interface behaviour
 * Copyright IMSI, Athena Research Center.
 *
 * What is not available now, in every page. Plain JavaScript: needs js/amnesia.js and no library.
 */
(function () {
  'use strict';

  // Dialogs at the end of <body>, so that they are never clipped by a panel.
  document.body.append(...document.querySelectorAll('.modal'));

  // Demographic hierarchies cannot be combined with other hierarchies (the server refuses it): once
  // there is one, whatever adds the other kind is grey, does nothing and says why.
  const WHY = {
    demographic: 'Demographic hierarchies are loaded: they cannot be combined with other hierarchies. '
      + 'Remove them (Hierarchy page) to load or generate others.',
    other: 'Hierarchies are loaded that cannot be combined with demographic hierarchies. '
      + 'Remove them (Hierarchy page) to use demographic data.'
  };
  const ADDS_OTHER = 'a[href="myhierarchywizard.html"], #autogenerateBtn, #loadhierBtn, a:has(#hierarchy)';
  const ADDS_DEMOGRAPHIC = '#demographicBtn';

  function makeUnavailable(selector, why) {
    document.querySelectorAll(selector).forEach((element) => {
      element.classList.add('unavailable');
      element.setAttribute('aria-disabled', 'true');
      element.title = why;
      element.querySelectorAll('input[type=file]').forEach((field) => { field.disabled = true; });
    });
  }

  // Before every other handler, also the inline ones.
  document.addEventListener('click', (e) => {
    const element = e.target.closest('.unavailable');
    if (element) {
      e.preventDefault();
      e.stopImmediatePropagation();
      alert(element.title);
    }
  }, true);

  call('gethierarchykind').then((kind) => {
    const note = (text) => {
      const place = document.getElementById('hierarchykind');
      if (place) {
        place.textContent = text;
      }
    };
    if (kind === 'demographic') {
      makeUnavailable(ADDS_OTHER, WHY.demographic);
      note(WHY.demographic);
      // The wizard itself, opened by its address.
      document.getElementById('formhier')?.replaceWith(make('div', { className: 'alert alert-warning', id: 'hierarchykind' }, WHY.demographic));
    } else if (kind === 'other') {
      makeUnavailable(ADDS_DEMOGRAPHIC, WHY.other);
      note('Demographic hierarchies cannot be combined with the loaded hierarchies.');
    } else {
      note('Use either demographic hierarchies or your own (loaded or generated): they cannot be combined.');
    }
  }, () => {});
})();
