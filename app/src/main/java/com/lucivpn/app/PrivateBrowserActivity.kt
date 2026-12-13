package com.lucivpn.app
import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.lucivpn.app.privacy.TrackerBlocker
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URLEncoder

/** Private WebView. It does not modify the fingerprint or traffic of other apps. */
class PrivateBrowserActivity : AppCompatActivity() {
 private lateinit var address:EditText
 private lateinit var webView:WebView
 private lateinit var progress:ProgressBar
 private lateinit var status:TextView
 @Volatile private var blockedCount=0

 @SuppressLint("SetJavaScriptEnabled")
 override fun onCreate(savedInstanceState:Bundle?) {
  super.onCreate(savedInstanceState)
  window.statusBarColor=Color.rgb(16,19,34); window.navigationBarColor=Color.rgb(16,19,34)
  val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(14),dp(12),dp(14),dp(8)); setBackgroundColor(Color.rgb(16,19,34)) }
  root.addView(TextView(this).apply { text="Luci • Navigation privée"; textSize=21f; setTextColor(Color.WHITE); setPadding(0,0,0,dp(10)); setTypeface(typeface,android.graphics.Typeface.BOLD) })
  val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
  address=EditText(this).apply {
   hint="Rechercher ou saisir une adresse HTTPS"; textSize=14f; isSingleLine=true; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
   setBackgroundColor(Color.rgb(35,41,61)); setPadding(dp(12),dp(8),dp(12),dp(8)); imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_GO
   setOnEditorActionListener { _, id, _ -> if(id==android.view.inputmethod.EditorInfo.IME_ACTION_GO){navigate();true}else false }
  }
  row.addView(address,LinearLayout.LayoutParams(0,dp(48),1f)); row.addView(button("Ouvrir",null,8){navigate()}); root.addView(row)
  progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max=100; visibility=View.GONE }
  root.addView(progress,LinearLayout.LayoutParams(-1,dp(3)))
  status=TextView(this).apply { text="Protection active • cookies tiers bloqués • Safe Browsing"; textSize=11f; setTextColor(Color.rgb(173,180,202)); setPadding(0,dp(7),0,dp(7)) }; root.addView(status)
  webView=WebView(this); configureWebView(); root.addView(webView,LinearLayout.LayoutParams(-1,0,1f))
  val controls=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
  controls.addView(button("Retour",1f){if(webView.canGoBack())webView.goBack()})
  controls.addView(button("Actualiser",1f){webView.reload()})
  controls.addView(button("Effacer et quitter",1.3f){clearPrivateDataAndFinish()})
  root.addView(controls,LinearLayout.LayoutParams(-1,dp(48))); setContentView(root)
  intent.getStringExtra(EXTRA_URL)?.takeIf{it.isNotBlank()}?.let{address.setText(it);navigate()}
 }

 @SuppressLint("SetJavaScriptEnabled")
 private fun configureWebView() {
  CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(webView,false)
  webView.settings.apply {
   javaScriptEnabled=true; domStorageEnabled=true; databaseEnabled=false; allowFileAccess=false; allowContentAccess=false
   javaScriptCanOpenWindowsAutomatically=false; setSupportMultipleWindows(false)
   mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW; cacheMode=WebSettings.LOAD_DEFAULT; safeBrowsingEnabled=true
  }
  webView.webViewClient=object:WebViewClient(){
   override fun shouldOverrideUrlLoading(view:WebView?,request:WebResourceRequest?):Boolean {
    val uri=request?.url?:return true
    if(uri.scheme!="https"&&uri.scheme!="http"){Toast.makeText(this@PrivateBrowserActivity,"Seules les adresses web HTTP(S) sont autorisées.",Toast.LENGTH_SHORT).show();return true}
    return false
   }
   override fun shouldInterceptRequest(view:WebView?,request:WebResourceRequest?):WebResourceResponse? {
    val url=request?.url?.toString()?:return super.shouldInterceptRequest(view,request)
    if(!request.isForMainFrame&&TrackerBlocker.shouldBlock(url)){
     blockedCount++
     runOnUiThread{status.text="Protection active • $blockedCount requête(s) de suivi bloquée(s)"}
     return WebResourceResponse("text/plain","utf-8",204,"Blocked",emptyMap(),ByteArrayInputStream(ByteArray(0)))
    }
    return super.shouldInterceptRequest(view,request)
   }
   override fun onPageStarted(view:WebView?,url:String?,favicon:android.graphics.Bitmap?){address.setText(url.orEmpty());progress.visibility=View.VISIBLE}
   override fun onPageFinished(view:WebView?,url:String?){progress.visibility=View.GONE;status.text="Bloqueur actif • $blockedCount requête(s) bloquée(s) • ${TrackerBlocker.blockedDomainCount()} domaines surveillés"}
   override fun onSafeBrowsingHit(view:WebView?,request:WebResourceRequest?,threatType:Int,callback:SafeBrowsingResponse?){callback?.backToSafety(true);Toast.makeText(this@PrivateBrowserActivity,"Page dangereuse bloquée par Safe Browsing.",Toast.LENGTH_LONG).show()}
  }
  webView.webChromeClient=object:WebChromeClient(){override fun onProgressChanged(view:WebView?,value:Int){progress.progress=value;progress.visibility=if(value in 1..99)View.VISIBLE else View.GONE}}
 }

 private fun navigate(){
  val raw=address.text.toString().trim();if(raw.isBlank())return
  val url=if(raw.contains(" ")||!raw.contains("."))"https://www.google.com/search?q="+URLEncoder.encode(raw,"UTF-8") else if(raw.startsWith("http://")||raw.startsWith("https://"))raw else "https://$raw"
  val valid=runCatching{val u=URI(url);(u.scheme=="https"||u.scheme=="http")&&!u.host.isNullOrBlank()}.getOrDefault(false)
  if(!valid){Toast.makeText(this,"Adresse invalide.",Toast.LENGTH_SHORT).show();return};webView.loadUrl(url)
 }
 private fun clearPrivateDataAndFinish(){
  webView.stopLoading();webView.clearHistory();webView.clearCache(true);webView.clearFormData()
  CookieManager.getInstance().removeAllCookies{CookieManager.getInstance().flush();WebStorage.getInstance().deleteAllData();finish()}
 }
 private fun button(label:String,weight:Float?=null,margin:Int=0,action:()->Unit):Button=Button(this).apply{
  text=label;textSize=11f;isAllCaps=false;setTextColor(Color.WHITE);backgroundTintList=android.content.res.ColorStateList.valueOf(Color.rgb(49,57,84));setOnClickListener{action()}
  val p=LinearLayout.LayoutParams(if(weight==null)ViewGroup.LayoutParams.WRAP_CONTENT else 0,ViewGroup.LayoutParams.MATCH_PARENT,weight?:0f);if(margin>0)p.marginStart=dp(margin);layoutParams=p
 }
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 override fun onDestroy(){if(::webView.isInitialized){webView.stopLoading();webView.destroy()};super.onDestroy()}
 companion object{const val EXTRA_URL="luci_private_browser_url"}
}
