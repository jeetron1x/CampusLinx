// Use Wrangler's local Workers runtime. No access to live Cloudflare resources.
const {Miniflare,convertV4MiniflareOptions}=require('miniflare')
const fs=require('node:fs')
const path=require('node:path')
const config=JSON.parse(fs.readFileSync(path.join(__dirname,"wrangler.jsonc"),"utf8"))
const {name,...limit}=config.ratelimits[0]
const opts={
  host:"127.0.0.1",port:443,https:true,httpsKey:fs.readFileSync(process.env.TLS_KEY,"utf8"),
  httpsCert:fs.readFileSync(process.env.TLS_CERT,"utf8"),
  workers:[{name:config.name,modules:true,scriptPath:path.join(__dirname,config.main),
  compatibilityDate:config.compatibility_date,
  ratelimits:{[name]:limit},
  durableObjects:{LOBBIES:{className:'GameLobby',useSQLite:true}}}]
}
const mf=new Miniflare(convertV4MiniflareOptions?convertV4MiniflareOptions(opts):opts)
mf.ready.then(()=>console.log('listening')).catch(e=>{console.error(e);process.exit(1)})
process.stdin.resume()
process.stdin.on('end',async()=>{await mf.dispose();process.exit(0)})
