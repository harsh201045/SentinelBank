// Two small helps. Signing in works without them.

// "Wrong password" is often only Caps Lock
for (const input of document.querySelectorAll('input[type=password]')) {
  const hint = document.createElement('p');
  hint.className = 'caps';
  hint.setAttribute('role', 'status');
  input.closest('.password')?.after(hint);
  const check = event => { hint.textContent = event.getModifierState?.('CapsLock') ? 'Caps Lock is on.' : ''; };
  input.addEventListener('keydown', check);
  input.addEventListener('keyup', check);
  input.addEventListener('blur', () => { hint.textContent = ''; });
}

// Shows that something happens after the click. The form itself already prevents a second one.
document.getElementById('kc-form-login')?.addEventListener('submit', () => {
  document.getElementById('kc-login').value = 'Signing in…';
});

// Back button: the browser may show the old page, with its button still switched off
window.addEventListener('pageshow', event => { if (event.persisted) window.location.reload(); });
