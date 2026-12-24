// Test the exact in-app script with synthetic, self-only Roblox responses.
const fs = require('node:fs')
const vm = require('node:vm')
const assert = require('node:assert/strict')
const script = fs.readFileSync(__dirname + '/../app/src/main/assets/roblox-presence.js', 'utf8')
async function run(path, origin, auth, presence, data) {
  const calls = []
  const window = {}
  const fetch = async (url, opts) => {
    calls.push(url)
    assert.equal(opts.credentials, 'include')
    assert.equal(opts.redirect, 'error')
    if (calls.length === 1) {
      assert.equal(url, 'https://users.roblox.com/v1/users/authenticated')
      return {ok: auth === 200, status: auth, json: async () => ({id: 42, name: 'Example'})}
    }
    assert.equal(url, 'https://presence.roblox.com/v1/presence/users')
    assert.equal(opts.method, 'POST')
    assert.deepEqual(JSON.parse(opts.body), {userIds: [42]})
    if (presence === -1) throw Error('offline')
    return {ok: presence === 200, status: presence, json: async () => ({userPresences: data})}
  }
  const started = vm.runInNewContext(script, {location:{origin,pathname:path}, window, fetch})
  await new Promise(resolve => setImmediate(resolve))
  return {started, calls, result: window.larpPresence}
}
async function test(){
  const home = 'https://www.roblox.com'
  const game = {userId: 42, userPresenceType: 2, placeId: 345, rootPlaceId: 76,
    universeId: 321, gameId: 'private-instance', lastLocation: 'ignored'}
  for(const [path,origin] of [['/login',home],['/home',home+'.example'],['/home','http://www.roblox.com'],['/settings',home]]) {
    const data=await run(path,origin,200,200,[game])
    assert(!data.started && data.calls.length===0)
  }
  const denied=await run('/home',home,401,200,[game])
  assert.equal(denied.calls.length,1)
  assert.equal(denied.result.status,'signin')
  for(const [status,expected] of [[-1,'unavailable'],[429,'busy'],[403,'unavailable'],[500,'unavailable']]){
    assert.equal((await run('/home',home,200,status,[game])).result.status,expected)
  }
  const own=await run('/en-us/home',home,200,200,[{userId: 7}, game])
  assert.deepEqual(JSON.parse(JSON.stringify(own.result)),{id:42,name:'Example',status:'game',subject:42,universe:321,place:76})
  for (const row of [{...game,userId:9},{...game,userPresenceType:0},{...game,userPresenceType:3},{...game,userPresenceType:1}]) {
    const {result}=await run('/home',home,200,200,[row])
    assert(!result.universe && !result.place)
  }
  console.log('Roblox browser checks passed. Verified page restrictions, self-only lookup, idle, Studio, missing data, offline and rate limits.')
}
test().catch(e=>{console.error(e);process.exitCode=1})
