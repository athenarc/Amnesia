/*!
 * Amnesia side menu
 * Copyright IMSI, Athena Research Center.
 *
 * The same in every page. It is made where its script is, with the entry of the page open:
 *   <nav class="navbar-static-side"><script src="js/menu.js" data-page="source"></script></nav>
 * Plain JavaScript: needs js/amnesia.js and no library. The look is in css/amnesia.css.
 */
(function () {
  'use strict';

  const script = document.currentScript;
  const page = script.dataset.page;

  /** An entry: a link, or a group with entries of its own. */
  function entry(id, icon, text, href, items) {
    const here = id !== null && id === page;
    const link = make('a', { href: href || '#' }, make('i', { className: `fa fa-${icon}` }), ' ', make('span', { className: 'nav-label' }, text));
    const item = make('li', { className: here ? 'active' : '' }, link);
    if (id) {
      link.id = id;
    }
    if (items) {
      link.append(make('span', { className: 'fa arrow' }));
      link.setAttribute('aria-expanded', here);
      item.append(make('ul', { className: 'nav nav-second-level' }, ...items));
      link.addEventListener('click', (e) => {
        e.preventDefault();
        toggle(item);
      });
    }
    return item;
  }

  const link = (text, href) => make('li', {}, make('a', { href }, text));

  /** An entry that chooses a file: the field of the file covers it. */
  function fileEntry(text, id) {
    const field = make('input', { type: 'file', name: 'file', id, onchange: () => uploadfile(id) });
    return make('li', {}, make('a', {}, make('form', {}, text, field)));
  }

  /** Only one group is open at a time. */
  function toggle(item) {
    const open = !item.classList.contains('active');
    [...menu.children].filter((other) => other === item || other.querySelector('ul')).forEach((other) => {
      other.classList.toggle('active', other === item && open);
      other.firstElementChild.setAttribute('aria-expanded', other === item && open);
    });
    if (open) {
      const list = item.querySelector('ul');
      list.animate([{ height: 0 }, { height: `${list.scrollHeight}px` }], { duration: 200, easing: 'ease' });
    }
  }

  const reset = entry(null, 'refresh', 'Reset');
  reset.firstElementChild.addEventListener('click', (e) => {
    e.preventDefault();
    restart();
  });
  const site = entry(null, 'at', 'Amnesia Website', 'https://amnesia.openaire.eu/');
  site.firstElementChild.target = '_blank';

  const menu = make('ul', { className: 'nav', id: 'side-menu' },
    make('li', { className: 'nav-header' }, make('div', { className: 'profile-element' }, make('img', { src: 'img/logo1.jpg', alt: 'Amnesia' }))),
    entry('home', 'home', 'Anonymization Wizard', 'index.html'),
    reset,
    entry('source', 'database', 'Source', null, [
      link('Manage', 'mydataset.html'),
      fileEntry('Load from Local Disk', 'datafile'),
      link('Load from Zenodo', 'myzenodoloadwizard.html'),
      link('Load from Dataverse Server', 'mydataverseloadwizard.html')]),
    entry('anonymized', 'database', 'Anonymized', null, [link('Manage', 'myanonymizeddataset.html')]),
    entry('hierarchy_step', 'sitemap', 'Hierarchy', null, [
      link('Manage', 'myhier.html'),
      fileEntry('Load from Local Disk', 'hierarchy'),
      link('Autogenerate', 'myhierarchywizard.html')]),
    entry('algorithms', 'lock', 'Algorithms', 'myalgorithms.html'),
    entry('sol_graph', 'line-chart', 'Solution Graph', 'mysolutiongraph.html'),
    entry('results', 'laptop', 'Results', 'myresults.html'),
    site);

  script.after(make('div', { className: 'sidebar-collapse' }, menu));
})();
