// Run with node mobile/tests/account-ui.test.js. These pages are synthetic.
const fs = require('node:fs')
const assert = require('node:assert/strict')
const vm = require('node:vm')
const script = fs.readFileSync(require.resolve('../shared/account-ui.js'), 'utf8')
const sites = require('../shared/accounts.json')
const samples = {
  netease: ['.m-tophead a.link', '.m-tophead .head img'],
  qq: ['.mod_top_login a.top_login__link', '.mod_top_login .top_login__user img'],
  kuwo: ['.nav_r .reg_text span', '.nav_r .user_img_out img'],
  kugou: ['.cmhead1_d5._login', '.cmhead1_d6 img'],
  '5sing': ['a.top_login_btn', '.top_user img']
}
for (const {id, url} of sites) {
  let clicks = 0
  let active = ''
  const signIn = {textContent:'登录',getClientRects:()=>[1],click:()=>clicks++}
  const location = new URL(url)
  const document = {querySelectorAll:css=>css.split(',').includes(active) ? [signIn] : []}
  const inspect = vm.runInNewContext(script,{location,document,getComputedStyle:()=>({visibility:'visible',opacity:'1'})})
  assert.equal(inspect(id,false),0)
  active = samples[id][0]
  assert.equal(inspect(id,false),-1)
  assert.equal(clicks,0)
  assert.equal(inspect(id,true),-1)
  assert.equal(clicks,1)
  active = samples[id][1]
  assert.equal(inspect(id,true),1)
  assert.equal(clicks,1)
  location.hostname += '.invalid'
  assert.equal(inspect(id,true),0)
  assert.equal(clicks,1)
}
console.log('PASS five platform header fixtures, unknown pages, manual login and origin checks')
