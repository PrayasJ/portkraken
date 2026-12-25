package io.github.prayasj.portkraken.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.prayasj.portkraken.core.library.Trailer
import org.json.JSONObject

/**
 * Plays a trailer in a web view: Android's own player can't read Steam's streams, and a library for
 * them would weigh more than this whole screen. It only opens the trailer's own address.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TrailerPlayer(trailer: Trailer, modifier: Modifier) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(Color.BLACK)
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webChromeClient = object : WebChromeClient() {
                    // Nothing in place of Android's big gray play symbol while it loads.
                    override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                }
                webViewClient = object : WebViewClient() {
                    // Links in a player ("watch on YouTube") stay closed.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame
                }
                val body = if (trailer.page.isNotEmpty()) PAGE.replace("@URL@", android.text.Html.escapeHtml(trailer.page))
                else VIDEO.replace("@MP4@", JSONObject.quote(trailer.video)).replace("@HLS@", JSONObject.quote(trailer.stream))
                loadDataWithBaseURL("https://portkraken.invalid/", HEAD + body, "text/html", "utf-8", null)
            }
        },
        onRelease = { it.loadUrl("about:blank"); it.destroy() },
        modifier = modifier,
    )
}

private const val HEAD = "<!doctype html><meta name=viewport content='width=device-width'>" +
    "<style>html,body{margin:0;height:100%;background:#000}video,iframe{width:100%;height:100%;border:0}</style>"

private const val PAGE = "<iframe src=\"@URL@\" allow='autoplay; fullscreen' allowfullscreen></iframe>"

/** An MP4 as it is; a stream by feeding its pieces to the video, some seconds ahead of what is playing. */
private const val VIDEO = """<video id=v controls autoplay playsinline></video><script>
const v=document.getElementById('v'),mp4=@MP4@,hls=@HLS@
const text=async u=>{const r=await fetch(u);if(!r.ok)throw 0;return r.text()}
const data=async u=>{const r=await fetch(u);if(!r.ok)throw 0;return r.arrayBuffer()}
async function list(u){const t=await text(u),s=[];let at=0,d=0,init=null
 for(const l of t.split('\n')){let m
  if(m=l.match(/^#EXT-X-MAP:.*URI="([^"]+)"/))init=new URL(m[1],u).href
  else if(m=l.match(/^#EXTINF:([\d.]+)/))d=+m[1]
  else if(l.trim()&&l[0]!='#'){s.push({u:new URL(l.trim(),u).href,at,end:at+d});at+=d}}
 return{init,s,len:at}}
async function stream(){const t=await text(hls),lines=t.split('\n');let best=null
 for(let i=0;i<lines.length;i++){const m=lines[i].match(/^#EXT-X-STREAM-INF:.*BANDWIDTH=(\d+)/);if(!m)continue
  const h=+(lines[i].match(/RESOLUTION=\d+x(\d+)/)||[0,0])[1],c=(lines[i].match(/CODECS="([^"]+)"/)||[0,''])[1]
  if(h<=1080&&(!best||+m[1]>best.b))best={b:+m[1],c:c.split(','),u:new URL(lines[i+1].trim(),hls).href}}
 const a=t.match(/#EXT-X-MEDIA:TYPE=AUDIO.*URI="([^"]+)"/),src=new MediaSource
 v.src=URL.createObjectURL(src);await new Promise(r=>src.onsourceopen=r)
 const tracks=[[best.u,'video/mp4; codecs="'+best.c.find(x=>!x.startsWith('mp4a'))+'"']]
 if(a)tracks.push([new URL(a[1],hls).href,'audio/mp4; codecs="'+(best.c.find(x=>x.startsWith('mp4a'))||'mp4a.40.2')+'"'])
 const all=[];for(const[u,type]of tracks)all.push({b:src.addSourceBuffer(type),l:await list(u),got:new Set})
 src.duration=Math.max(...all.map(x=>x.l.len))
 for(const x of all)feed(x)}
const put=(b,d)=>new Promise((ok,no)=>{b.onupdateend=ok;b.onerror=no;b.appendBuffer(d)})
async function feed(x){await put(x.b,await data(x.l.init))
 for(;;){const n=x.l.s.findIndex((s,i)=>!x.got.has(i)&&s.end>v.currentTime&&s.at<v.currentTime+25)
  if(n<0){await new Promise(r=>setTimeout(r,400));continue}
  try{await put(x.b,await data(x.l.s[n].u));x.got.add(n)}catch(e){await new Promise(r=>setTimeout(r,1000))}}}
let tried=false;const other=()=>{if(!tried&&hls){tried=true;stream().catch(()=>{})}}
v.onerror=other
if(hls){stream().then(()=>tried=true).catch(()=>{if(mp4)v.src=mp4})}else v.src=mp4
</script>"""
