/*!
 * Amnesia helpers: calls to the back end, and elements
 * Copyright IMSI, Athena Research Center.
 *
 * Plain JavaScript: needs no library. Loaded before every other script of Amnesia.
 *
 *   call('savemask', { column: 2 }).then((answer) => ..., problem('Problem with saving the mask'));
 *   make('p', { className: 'note' }, 'Column ', make('b', {}, name));
 */
(function () {
  'use strict';

  /** A call that failed. `reason` is what the back end says about it: not the general "Internal Server Error". */
  class CallError extends Error {
    constructor(status, answer) {
      super((answer && answer.Message) || '');
      this.status = status; // 0: there was no answer
      this.reason = this.message || (answer && !answer.path && answer.error) || '';
    }
  }

  /** An array is sent as name[], once for each of its values. What is undefined is not sent. */
  function parametersOf(fields) {
    const parameters = new URLSearchParams();
    Object.entries(fields).forEach(([name, value]) => {
      if (Array.isArray(value)) {
        value.forEach((one) => parameters.append(`${name}[]`, one ?? ''));
      } else if (value !== undefined) {
        parameters.append(name, value ?? '');
      }
    });
    return parameters;
  }

  /**
   * Calls the back end. The promise gives what it answers: an object, or a text. An answer without content is the
   * empty text. It is rejected with a CallError.
   */
  window.call = async function (action, fields = {}, method = 'POST') {
    const parameters = fields instanceof FormData ? fields : parametersOf(fields);
    const get = method === 'GET';
    let response;
    let text;
    try {
      const query = get ? `${parameters}` : '';
      response = await fetch(`action/${action}${query && `?${query}`}`, { method, body: get ? undefined : parameters, cache: 'no-store' });
      text = await response.text();
    } catch {
      throw new CallError(0);
    }
    let answer = text;
    if (text && /\bjson\b/.test(response.headers.get('Content-Type'))) {
      try {
        answer = JSON.parse(text);
      } catch {
        throw new CallError(response.status);
      }
    }
    if (!response.ok) {
      throw new CallError(response.status, answer);
    }
    return answer;
  };

  /** Covers the page while something is being done. */
  window.busy = function (on) {
    const spinner = document.getElementById('spinner');
    if (spinner) {
      spinner.style.display = on ? '' : 'none';
    }
  };

  /** What to do when a call fails: the user is told, with the reason if the back end gave one. */
  window.problem = function (text) {
    return (error) => {
      busy(false);
      alert(error.reason ? `${text}\n${error.reason}` : text);
      return error;
    };
  };

  /**
   * An element. Values of the dataset are put in the page only with it, as properties or as text: never as HTML, which
   * could run them as script.
   */
  window.make = function (tag, properties, ...children) {
    const element = Object.assign(document.createElement(tag), properties);
    element.append(...children);
    return element;
  };

  /** The dialog with the given id: dialog('popup').show(), dialog('popup').hide(). */
  window.dialog = (id) => bootstrap.Modal.getOrCreateInstance(document.getElementById(id));

  /** Shows or hides the element with the given id, if the page has it. */
  window.show = function (id, on) {
    const element = document.getElementById(id);
    if (element) {
      element.style.display = on ? '' : 'none';
    }
  };
})();
