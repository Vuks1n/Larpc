// Executed only in the separate Roblox home reader. Never runs on the login screen.
// The browser handles the session. No cookie, form or server data is read into the app.
(function () {
  'use strict';
  if (location.origin !== 'https://www.roblox.com' ||
      !/^\/(?:[a-z]{2}(?:-[a-z]{2})?\/)?home\/?$/i.test(location.pathname)) return false;
  window.larpPresence = null;
  const opts = {credentials: 'include', cache: 'no-store', redirect: 'error'};
  function finish(data) {
    window.larpPresence = data;
  }
  async function check() {
    const auth = await fetch('https://users.roblox.com/v1/users/authenticated', opts);
    if (!auth.ok) return finish({status: auth.status === 401 ? 'signin' : 'unavailable'});
    const me = await auth.json();
    if (!Number.isSafeInteger(me.id) || me.id <= 0 || typeof me.name !== 'string')
      return finish({status: 'signin'});
    const result = {id: me.id, name: me.name, status: 'unavailable'};
    try {
      const response = await fetch('https://presence.roblox.com/v1/presence/users', {
        credentials: 'include', redirect: 'error', method: 'POST',
        headers: {'Content-Type': 'application/json'}, body: JSON.stringify({userIds: [me.id]})
      });
      if (response.status === 429) result.status = 'busy';
      if (response.ok) {
        const list = (await response.json()).userPresences;
        const activity = Array.isArray(list) && list.find(item => item && item.userId === me.id);
        if (activity) {
          result.status = 'idle';
          if (activity.userPresenceType === 2) {
            const place = activity.rootPlaceId || activity.placeId;
            result.status = 'game';
            result.subject = me.id;
            result.universe = Number.isSafeInteger(activity.universeId) ? activity.universeId : 0;
            result.place = Number.isSafeInteger(place) ? place : 0;
          }
        }
      }
    } catch (ignored) {}
    finish(result);
  }
  check().catch(() => finish({status: 'unavailable'}));
  return true;
})()
