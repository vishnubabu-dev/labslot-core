let token = localStorage.getItem('labslot_token') || '';
const $ = id => document.getElementById(id);
const msg = t => { $('msg').textContent = t; };

function headers() {
  return token ? { 'Content-Type': 'application/json', 'Authorization': 'Bearer ' + token }
               : { 'Content-Type': 'application/json' };
}
async function api(path, opts = {}) {
  const res = await fetch((window.LABSLOT_API_BASE || '') + path, { ...opts, headers: headers() });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.message || ('HTTP ' + res.status));
  return data;
}
function slot() { return { startTime: $('start').value, endTime: $('end').value }; }

async function login() {
  try {
    const d = await api('/api/auth/login', { method: 'POST',
      body: JSON.stringify({ email: $('email').value, password: $('password').value }) });
    token = d.token; localStorage.setItem('labslot_token', token);
    $('who').textContent = d.email + ' (' + d.role + ')'; msg('Logged in'); loadMine();
  } catch (e) { msg(e.message); }
}
async function register() {
  try {
    const d = await api('/api/auth/register', { method: 'POST',
      body: JSON.stringify({ email: $('email').value, password: $('password').value,
                             fullName: 'LabSlot User', role: 'STUDENT' }) });
    token = d.token; localStorage.setItem('labslot_token', token);
    $('who').textContent = d.email + ' (' + d.role + ')'; msg('Registered'); loadMine();
  } catch (e) { msg(e.message); }
}
async function search() {
  try {
    const q = new URLSearchParams({ start: $('start').value, end: $('end').value,
      minCapacity: $('cap').value, type: $('type').value });
    const rooms = await api('/api/rooms/availability?' + q);
    $('rooms').innerHTML = rooms.map(r =>
      `<li><b>${r.name}</b> — ${r.building}, cap ${r.capacity}, ${r.type}
       <button onclick="book(${r.id})">Book</button>
       <button onclick="waitlist(${r.id})">Waitlist</button></li>`).join('')
      || '<li>No rooms available for that slot.</li>';
  } catch (e) { msg(e.message); }
}
async function book(roomId) {
  try { await api('/api/bookings', { method: 'POST', body: JSON.stringify({ roomId, ...slot() }) });
        msg('Booked'); loadMine(); search(); }
  catch (e) { msg(e.message); }
}
async function waitlist(roomId) {
  try { await api('/api/waitlist', { method: 'POST', body: JSON.stringify({ roomId, ...slot() }) });
        msg('Waitlisted'); loadMine(); }
  catch (e) { msg(e.message); }
}
async function cancelBooking(id) {
  try { await api('/api/bookings/' + id, { method: 'DELETE' }); msg('Cancelled'); loadMine(); }
  catch (e) { msg(e.message); }
}
async function loadMine() {
  if (!token) return;
  try {
    const mine = await api('/api/bookings/me');
    $('mine').innerHTML = mine.map(b =>
      `<li>${b.roomName} ${b.startTime} → ${b.endTime} [${b.status}]
       ${b.status === 'CONFIRMED' ? `<button onclick="cancelBooking(${b.id})">Cancel</button>` : ''}</li>`).join('')
      || '<li>None</li>';
    const wait = await api('/api/waitlist/me');
    $('wait').innerHTML = wait.map(w =>
      `<li>${w.roomName} ${w.startTime} → ${w.endTime} [${w.status}]</li>`).join('') || '<li>None</li>';
  } catch (e) { msg(e.message); }
}
// Default slot: tomorrow 10:00–11:00 local.
(function init() {
  const d = new Date(Date.now() + 86400000);
  const fmt = x => x.toISOString().slice(0, 16);
  d.setHours(10, 0, 0, 0); $('start').value = fmt(d);
  d.setHours(11, 0, 0, 0); $('end').value = fmt(d);
  loadMine();
})();
