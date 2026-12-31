'use strict';
// A conservative local UI validator, not a provider-side beneficiary verification.
function validatePayment(input) {
  const name = String(input.name ?? '').trim();
  const vpa = String(input.vpa ?? '').trim();
  const amount = String(input.amount ?? '').trim();
  const note = String(input.note ?? '').trim();
  const controls = /[\x00-\x1f\x7f\u202a-\u202e\u2066-\u2069]/u;
  if (!name || name.length > 80 || controls.test(name)) throw Error('Enter a valid recipient name.');
  if (vpa.length > 150 || !/^[a-zA-Z0-9][a-zA-Z0-9._-]*@[a-zA-Z0-9][a-zA-Z0-9.-]*$/.test(vpa)) throw Error('Enter a valid UPI ID format.');
  if (!/^\d{1,6}(\.\d{1,2})?$/.test(amount)) throw Error('Enter an amount with up to two decimal places.');
  const [whole, fraction = ''] = amount.split('.');
  const paise = Number(whole) * 100 + Number(fraction.padEnd(2, '0'));
  // Example local per-request ceiling; native code must independently enforce it.
  if (paise < 1 || paise > 1000000) throw Error('Amount must be ₹0.01–₹10,000.');
  if (note.length > 80 || controls.test(note)) throw Error('Invalid note.');
  return {name, vpa, amount: `${Math.floor(paise / 100)}.${String(paise % 100).padStart(2, '0')}`, note};
}
if (typeof module !== 'undefined') module.exports = {validatePayment};
if (typeof document !== 'undefined') {
  const $ = id => document.getElementById(id);
  const bridge = window.NeuroPay;
  const native = !!bridge && typeof bridge.postMessage === 'function';
  let draft = null, active = false;
  $('mode').textContent = native ? 'Native review available' : 'Preview only — no payment capability';
  const status = (state, message) => { $('state').textContent = state; $('message').textContent = message; };
  $('payment-form').addEventListener('submit', e => {
    e.preventDefault();
    if (active) return;
    try {
      draft = validatePayment({name:$('name').value,vpa:$('vpa').value,amount:$('amount').value,note:$('note').value});
      $('details').textContent = `${draft.name}\n${draft.vpa}\n₹${draft.amount}${draft.note ? '\n'+draft.note : ''}`;
      $('confirm').disabled = !native;
      $('dialog').showModal();
      status('Review required', native ? 'Check recipient and amount.' : 'Connect the trusted native Android bridge to continue.');
    } catch(e) { status('Invalid input',e.message); }
  });
  $('cancel').onclick = () => $('dialog').close();
  $('dialog').addEventListener('close', () => { draft = null; });
  $('confirm').onclick = () => {
    if (!native || active || !draft) return;
    const request = {type:'prepare', ...draft};
    active = true; $('review').disabled = true;
    $('dialog').close();
    status('Awaiting native review','Complete confirmation in the Android dialog.');
    try { bridge.postMessage(JSON.stringify(request)); }
    catch { active=false; $('review').disabled=false; status('Bridge unavailable','No payment was launched by this interface.'); }
  };
  if (native) bridge.onmessage = e => {
    const states = {
      cancelled:['Cancelled','Native confirmation was cancelled.'],
      rejected:['Not launched','Native validation or app availability check failed.'],
      launched:['Awaiting authorization','Complete or cancel the payment in your UPI app.'],
      unknown:['Unverified result','Check your UPI app or bank. Do not retry an uncertain payment.']
    };
    if (!Object.hasOwn(states,e.data)) return;
    status(...states[e.data]);
    if (e.data === 'cancelled' || e.data === 'rejected') {active=false;$('review').disabled=false;}
    if (e.data === 'unknown') $('reset').hidden=false;
  };
  $('reset').onclick = () => {
    // Native remains the authority for outstanding requests; this only clears the UI.
    if (!window.confirm('Have you checked the payment status in your UPI app or bank? Do not retry an uncertain transfer.')) return;
    active=false; $('review').disabled=false; $('reset').hidden=true;
    status('Ready','Previous result not verified here. Native restrictions still apply.');
  };
}
