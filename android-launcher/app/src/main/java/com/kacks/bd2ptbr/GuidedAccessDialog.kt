package com.kacks.bd2ptbr

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.*
import android.view.animation.AlphaAnimation
import android.view.animation.AnimationSet
import android.view.animation.TranslateAnimation
import android.widget.*
import com.kacks.bd2ptbr.core.*
import kotlin.math.abs

/** Resumable illustrated setup; browsing never changes Android settings. */
class GuidedAccessDialog(private val activity: Activity, private val controller: LauncherController,
                         initialPage: String? = null, initialReview: Boolean = false) {
    private val ink=Color.rgb(243,242,239)
    private val muted=Color.rgb(180,189,200)
    private val cream=Color.rgb(226,219,202)
    private val prefs=activity.getSharedPreferences("access-guide",Activity.MODE_PRIVATE)
    private val installer=ShizukuInstaller.get(activity)
    private var status=controller.accessStatus()
    private fun phase()=when(status.step) {
        AccessStep.STORAGE->GuidePhase.STORAGE
        AccessStep.INSTALL,AccessStep.UPDATE->GuidePhase.INSTALL
        AccessStep.START->GuidePhase.START
        AccessStep.AUTHORIZE->GuidePhase.AUTHORIZE
        AccessStep.READY->GuidePhase.READY
    }
    private var review=initialReview
    private var pageId=initialPage?:AccessGuide.firstPage(phase(),Build.VERSION.SDK_INT,
        prefs.getBoolean("completed",false),prefs.getString("page",null))
    private var background:Bitmap?=null
    private val root=FrameLayout(activity)
    private val backdrop=ImageView(activity).apply { scaleType=ImageView.ScaleType.FIT_XY }
    private var card:LinearLayout?=null
    private var viewport:FrameLayout?=null
    private var footer:LinearLayout?=null
    private var actualStatus:TextView?=null
    private var parts:LinearLayout?=null
    private var lastKey=""
    private var lastInstallSuccess=false
    private var confirmationTried=false
    private var landscape=false
    private var compactLandscape=false
    private val dialog=object:Dialog(activity,android.R.style.Theme_Material_NoActionBar) {
        override fun onWindowFocusChanged(hasFocus:Boolean) {
            super.onWindowFocusChanged(hasFocus)
            if(hasFocus)root.post { refreshAccess();maybeConfirmInstall() }
        }
    }
    val isShowing get()=dialog.isShowing
    val currentPage get()=pageId
    val reviewing get()=review
    private fun dp(n:Int)=(n*activity.resources.displayMetrics.density+.5f).toInt()
    private fun label(value:String,size:Float=15f,color:Int=ink,bold:Boolean=false)=TextView(activity).apply {
        text=value;textSize=size;setTextColor(color);includeFontPadding=false
        typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
    }
    private fun shape(fill:Int,radius:Int=10,border:Int=0)=GradientDrawable().apply {
        setColor(fill);cornerRadius=dp(radius).toFloat();if(border!=0)setStroke(dp(1),border)
    }
    private fun button(value:String,primary:Boolean=false,action:()->Unit)=Button(activity).apply {
        text=value;isAllCaps=false;textSize=14f;minWidth=0;minimumWidth=0
        minHeight=dp(48);minimumHeight=dp(48);setPadding(dp(12),dp(5),dp(12),dp(5))
        setTextColor(if(primary)Color.rgb(17,22,29) else ink)
        typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        background=RippleDrawable(ColorStateList.valueOf(0x307F8790),shape(if(primary)cream else 0xFF242C37.toInt()),null)
        stateListAnimator=null;setOnClickListener { action() }
    }
    private fun pages():List<GuidePage> {
        if(status.legacy&&!review&&status.step==AccessStep.STORAGE)return listOf(GuidePage("storage",0,
            "Autorize o armazenamento","Seu Android permite o acesso comum. Toque abaixo e escolha Permitir na janela do sistema. Você não precisa do Shizuku neste aparelho.",
            "Depois, feche o jogo para instalar a tradução.","Permissão do Android",listOf("BD2 PT-BR","Arquivos e armazenamento","Permitir"),2,GuideAction.STORAGE,"Autorizar armazenamento"))
        return AccessGuide.pages(if(review)maxOf(30,Build.VERSION.SDK_INT)else Build.VERSION.SDK_INT,Build.MANUFACTURER)
    }
    private fun page():GuidePage {
        val value=pages().firstOrNull {it.id==pageId}?:pages().last()
        if(value.part==1&&!review&&status.step !in setOf(AccessStep.INSTALL,AccessStep.UPDATE))return value.copy(
            title="Shizuku já está instalado",instruction="O launcher já encontrou o Shizuku neste aparelho. Não é necessário instalá-lo novamente. Siga a parte 2 para iniciar o acesso.",
            expected="Abra o Shizuku ou avance para as próximas instruções.",action=GuideAction.SHIZUKU,button="Abrir Shizuku")
        if(value.id=="done"&&!review&&status.step!=AccessStep.READY)return value.copy(
            title="Ainda falta liberar o acesso",instruction="Ler o guia não concede as permissões automaticamente. Toque abaixo para voltar à etapa que falta.",
            expected="O launcher só mostrará acesso pronto quando o Android ou o Shizuku confirmar a autorização.",button="Conferir acesso")
        if(value.id=="done"&&!review&&status.legacy)return value.copy(
            instruction="Seu Android permite o acesso comum: não é necessário usar Shizuku. Feche o jogo e instale a tradução. Depois, abra o BD2 oficial com os textos em Inglês.")
        return if(value.id=="start"&&!review&&prefs.getBoolean("completed",false))value.copy(
            title="Reative o acesso",
            instruction="Você já configurou este aparelho. Confira o Wi-Fi e a depuração sem fio, abra o Shizuku e toque em Começar. Em geral não é preciso parear novamente. Para apenas jogar com a tradução instalada, essa reativação não é necessária.") else value
    }
    private fun refreshAccess() {
        val before=phase();status=controller.accessStatus()
        if(!review&&before!=phase()) {
            pageId=AccessGuide.firstPage(phase(),Build.VERSION.SDK_INT,prefs.getBoolean("completed",false),null)
            if(status.step==AccessStep.READY)prefs.edit().putBoolean("completed",true).apply()
        }
        render()
    }
    private val observer:(LauncherState)->Unit={refreshAccess()}
    private val installObserver:(DependencyInstallState)->Unit={ state->
        if(!state.confirmation)confirmationTried=false
        if(state.installed&&!lastInstallSuccess){lastInstallSuccess=true;refreshAccess();controller.recheckEnvironment()}
        render();maybeConfirmInstall()
    }
    fun show() {
        if(!review&&!status.legacy&&status.step==AccessStep.READY)prefs.edit().putBoolean("completed",true).apply()
        background=blurredLauncher();backdrop.setImageBitmap(background)
        root.addView(backdrop,FrameLayout.LayoutParams(-1,-1))
        root.addView(View(activity).apply {setBackgroundColor(0x99060A10.toInt())},FrameLayout.LayoutParams(-1,-1))
        root.setOnApplyWindowInsetsListener { _,insets->
            @Suppress("DEPRECATION")
            val edge=if(Build.VERSION.SDK_INT>=30)insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                .let {Rect(it.left,it.top,it.right,it.bottom)}
            else Rect(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            root.setPadding(edge.left,edge.top,edge.right,edge.bottom);root.post {build()};insets
        }
        root.addOnLayoutChangeListener { _,l,t,r,b,ol,ot,or,ob->if(r-l!=or-ol||b-t!=ob-ot)build() }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);dialog.setContentView(root);dialog.setCanceledOnTouchOutside(false)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));setDimAmount(0f)
            if(Build.VERSION.SDK_INT>=30)setDecorFitsSystemWindows(false)
            else { @Suppress("DEPRECATION") val flags=View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;decorView.systemUiVisibility=flags }
        }
        dialog.setOnDismissListener {
            controller.stopObserving(observer);installer.stopObserving(installObserver)
            backdrop.setImageDrawable(null);background?.recycle();background=null
        }
        dialog.show();dialog.window?.setLayout(-1,-1);root.requestApplyInsets();root.post {build()}
        controller.observe(observer);installer.observe(installObserver)
    }
    fun dismiss()=dialog.dismiss()
    fun onHostResumed(){if(dialog.isShowing){refreshAccess();maybeConfirmInstall()}}
    fun onInstallPermissionReturned() {
        if(activity.packageManager.canRequestPackageInstalls())navigate("install-confirm")
        else message("A autorização não foi concedida. Você pode tentar novamente ou instalar o Shizuku pela Google Play.")
    }
    private fun build() {
        val w=root.width-root.paddingLeft-root.paddingRight
        val h=root.height-root.paddingTop-root.paddingBottom
        if(w<=0||h<=0)return
        landscape=w>h;compactLandscape=landscape&&h<dp(500);card?.let {root.removeView(it)}
        val surface=LinearLayout(activity).apply {
            orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(12),dp(20),dp(14))
            background=shape(0xFF111720.toInt(),20,0xFF394553.toInt());elevation=dp(14).toFloat()
        }
        card=surface
        root.addView(surface,FrameLayout.LayoutParams(minOf(w-dp(24),dp(if(landscape)920 else 520)),
            minOf(h-dp(24),dp(if(landscape)510 else 760)),Gravity.CENTER))
        val heading=LinearLayout(activity).apply {gravity=Gravity.CENTER_VERTICAL}
        heading.addView(label("Preparar acesso",if(compactLandscape)17f else 20f,ink,true).apply {
            if(BuildConfig.DEBUG)setOnLongClickListener {
                val settings=activity.getSharedPreferences("connection",Activity.MODE_PRIVATE)
                val input=EditText(activity).apply {setText(settings.getString("qaFeed",BuildConfig.ANDROID_FEED));isSingleLine=true}
                AlertDialog.Builder(activity).setTitle("Canal de laboratório").setView(input).setNegativeButton("Cancelar",null)
                    .setPositiveButton("Usar canal"){_,_->settings.edit().putString("qaFeed",input.text.toString().trim()).apply();controller.refresh()}.show()
                true
            }
        },LinearLayout.LayoutParams(0,-2,1f))
        parts=LinearLayout(activity).apply {gravity=Gravity.CENTER_VERTICAL}
        if(compactLandscape)heading.addView(parts,LinearLayout.LayoutParams(dp(330),dp(48)))
        heading.addView(button("?") {
            AlertDialog.Builder(activity).setTitle("Como usar este guia")
                .setMessage("Deslize para os lados ou use Voltar e Próximo.\n\nOs botões abrem a tela certa. Quando estiver em outro aplicativo ou nas configurações, use Recentes para voltar ao BD2 PT-BR e continuar deste passo.\n\nVocê também pode fechar o guia: o passo fica guardado.")
                .setPositiveButton("Entendi",null).show()
        }.apply {contentDescription="Como usar e voltar a este guia";background=ColorDrawable(Color.TRANSPARENT);textSize=20f},LinearLayout.LayoutParams(dp(48),dp(48)))
        heading.addView(button("×"){dismiss()}.apply {
            contentDescription="Fechar guia e guardar meu passo";background=ColorDrawable(Color.TRANSPARENT);textSize=25f
        },LinearLayout.LayoutParams(dp(48),dp(48)))
        surface.addView(heading)
        if(!compactLandscape)surface.addView(parts,LinearLayout.LayoutParams(-1,dp(48)))
        actualStatus=label("",12f,muted).apply {setPadding(0,dp(7),0,dp(7))}
        surface.addView(actualStatus,LinearLayout.LayoutParams(-1,-2))
        viewport=SwipeFrame(activity){delta->move(delta)}
        surface.addView(viewport,LinearLayout.LayoutParams(-1,0,1f))
        footer=LinearLayout(activity).apply {gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(10),0,0)}
        surface.addView(footer,LinearLayout.LayoutParams(-1,-2));lastKey="";render()
    }
    private fun render(direction:Int=0) {
        if(card==null)return
        val current=page();pageId=current.id
        val key="$pageId|$review|${status.step}|${controller.state.busy}|${installer.state}|$landscape"
        if(key==lastKey)return
        lastKey=key;if(!review)prefs.edit().putString("page",pageId).apply()
        val row=parts?:return;row.removeAllViews();row.visibility=if(status.legacy&&!review)View.GONE else View.VISIBLE
        listOf("1 · Instalar","2 · Iniciar","3 · Autorizar").forEachIndexed {i,title->
            row.addView(label(title,12f,if(current.part==i+1)cream else muted,true).apply {
                gravity=Gravity.CENTER;background=shape(if(current.part==i+1)0xFF313A47.toInt()else Color.TRANSPARENT,7)
                setOnClickListener {navigate(pages().first {it.part==i+1}.id)}
            },LinearLayout.LayoutParams(0,-1,1f).apply {if(i>0)leftMargin=dp(4)})
        }
        actualStatus?.text=when {
            review->"Guia ilustrativo · seu acesso atual não será alterado"
            installer.state.message.isNotEmpty()&&current.part==1->installer.state.message
            status.legacy->if(status.step==AccessStep.READY)"Acesso comum disponível · Shizuku dispensado"else"Uma permissão e você poderá continuar"
            status.step==AccessStep.READY->"✓ Acesso autorizado"
            status.step==AccessStep.AUTHORIZE->"✓ Shizuku em execução · falta autorizar o BD2 PT-BR"
            status.step==AccessStep.START->"✓ Shizuku detectado · siga a parte 2"
            else->"O instalador oficial do Shizuku já está incluído"
        }
        val body=LinearLayout(activity).apply {orientation=if(landscape)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL}
        body.addView(GuideIllustration(activity,current),if(landscape)LinearLayout.LayoutParams(0,-1,.43f).apply {rightMargin=dp(20)}
            else LinearLayout.LayoutParams(-1,0,.42f).apply {bottomMargin=dp(10)})
        val scroll=ScrollView(activity).apply {isFillViewport=true;clipToPadding=false}
        val content=LinearLayout(activity).apply {orientation=LinearLayout.VERTICAL};scroll.addView(content)
        body.addView(scroll,if(landscape)LinearLayout.LayoutParams(0,-1,.57f)else LinearLayout.LayoutParams(-1,0,.58f))
        content.addView(label(current.title,if(landscape)21f else 22f,ink,true).apply {id=R.id.access_guide_title},LinearLayout.LayoutParams(-1,-2))
        content.addView(label(current.instruction,if(landscape)14f else 15f).apply {setLineSpacing(dp(2).toFloat(),1f)},
            LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(10)})
        content.addView(label(current.expected,13f,cream).apply {setLineSpacing(dp(2).toFloat(),1f);setPadding(dp(10),dp(9),dp(10),dp(9));background=shape(0xFF202A35.toInt(),8)},
            LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(12)})
        if(!compactLandscape&&current.action!=GuideAction.NONE) {
            val title=if(current.action==GuideAction.INSTALL&&installer.state.confirmation)"Confirmar instalação"else current.button
            content.addView(button(title,true){perform(current)}.apply {id=R.id.access_guide_action;isEnabled=(!review||current.action==GuideAction.FINISH)&&!controller.state.busy&&!installer.state.busy;alpha=if(review&&current.action!=GuideAction.FINISH).45f else 1f},
                LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(12)})
        }
        if(current.part==1)content.addView(button("Usar a Google Play"){playStore()}.apply {isEnabled=!review;alpha=if(review).45f else 1f},LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(5)})
        if(current.id=="start"&&prefs.getBoolean("completed",false)&&!review)content.addView(button("Reativar depuração sem fio"){wirelessSettings()},LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(5)})
        val view=viewport?:return;view.removeAllViews();view.addView(body,FrameLayout.LayoutParams(-1,-1))
        if(direction!=0)body.startAnimation(AnimationSet(true).apply {
            duration=180;addAnimation(AlphaAnimation(.2f,1f));addAnimation(TranslateAnimation(1,direction*.08f,1,0f,1,0f,1,0f))
        })
        val navigation=footer?:return;navigation.removeAllViews()
        val index=pages().indexOfFirst {it.id==pageId}
        navigation.addView(button(if(pageId=="done")"Rever guia"else"Voltar") {
            if(pageId=="done"){review=true;navigate("overview")}else move(-1)
        }.apply {id=R.id.access_guide_previous;isEnabled=index>0||pageId=="done"},LinearLayout.LayoutParams(-2,dp(48)))
        val footerAction=compactLandscape&&current.action!=GuideAction.NONE
        navigation.addView(label("${index+1} / ${pages().size}\n‹ Deslize ›",12f,muted).apply {
            id=R.id.access_guide_counter
            gravity=Gravity.CENTER;contentDescription="Tela ${index+1} de ${pages().size}. Deslize para os lados."
        },LinearLayout.LayoutParams(if(footerAction)dp(72)else 0,dp(48),if(footerAction)0f else 1f))
        if(footerAction)navigation.addView(button(if(current.action==GuideAction.INSTALL&&installer.state.confirmation)"Confirmar instalação"else current.button,true){perform(current)}.apply {
            id=R.id.access_guide_action;isEnabled=(!review||current.action==GuideAction.FINISH)&&!controller.state.busy&&!installer.state.busy;alpha=if(review&&current.action!=GuideAction.FINISH).45f else 1f
        },LinearLayout.LayoutParams(0,dp(48),1f).apply {rightMargin=dp(8)})
        navigation.addView(button(if(pageId=="done")"Fechar"else"Próximo") {
            if(pageId=="done")dismiss()else move(1)
        }.apply {id=R.id.access_guide_next},LinearLayout.LayoutParams(-2,dp(48)))
    }
    private fun move(delta:Int) {
        val values=pages();val index=values.indexOfFirst {it.id==pageId}.coerceAtLeast(0)
        val next=(index+delta).coerceIn(0,values.lastIndex)
        if(next!=index){pageId=values[next].id;render(delta)}
    }
    private fun navigate(id:String){pageId=id;lastKey="";render(1)}
    private fun launch(intent:Intent) {
        try {activity.startActivity(intent)}catch(_:Exception){message("Essa tela não abriu neste aparelho. Siga o caminho mostrado na ilustração e volte ao launcher.")}
    }
    private fun message(text:String)=AlertDialog.Builder(activity).setMessage(text).setPositiveButton("Entendi",null).show()
    private fun wirelessSettings() {
        val direct=Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS")
        launch(if(direct.resolveActivity(activity.packageManager)!=null)direct else Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    }
    private fun playStore() {
        try {activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id=$SHIZUKU_PACKAGE")).setPackage("com.android.vending"))}
        catch(_:Exception){launch(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id=$SHIZUKU_PACKAGE")))}
    }
    private fun perform(page:GuidePage) {
        if(review&&page.action!=GuideAction.FINISH)return
        when(page.action) {
            GuideAction.STORAGE->activity.requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE,Manifest.permission.WRITE_EXTERNAL_STORAGE),101)
            GuideAction.INSTALL->{
                if(installer.state.confirmation){confirmationTried=false;maybeConfirmInstall();return}
                if(!activity.packageManager.canRequestPackageInstalls()) {
                    if(page.id!="install-permission")navigate("install-permission")
                    else activity.startActivityForResult(AppUpdate.permissionIntent(activity),ShizukuInstaller.PERMISSION_REQUEST)
                }else if(page.id=="install-permission")navigate("install-confirm")
                else {navigate("install-confirm");installer.install()}
            }
            GuideAction.WIFI->launch(Intent(Settings.ACTION_WIFI_SETTINGS))
            GuideAction.ABOUT->launch(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
            GuideAction.DEVELOPER->{try{activity.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))}catch(_:Exception){message("Primeiro ative o modo desenvolvedor na tela anterior. Depois volte a este passo.")}}
            GuideAction.WIRELESS->wirelessSettings()
            GuideAction.SHIZUKU->activity.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let(::launch)?:navigate("install")
            GuideAction.NOTIFICATIONS->{AlertDialog.Builder(activity).setTitle("A notificação não apareceu?")
                .setMessage("1. No Shizuku, toque em Pareamento.\n2. Confira se as notificações dele estão permitidas.\n3. Deixe a janela do código aberta e puxe as notificações.\n\nSe continuar procurando o serviço, mantenha o Shizuku ativo em segundo plano e confira o Wi-Fi.")
                .setNegativeButton("Voltar",null).setPositiveButton("Notificações do Shizuku"){_,_->
                    launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,SHIZUKU_PACKAGE))}.show()}
            GuideAction.AUTHORIZE->if(status.step==AccessStep.AUTHORIZE&&!controller.accessPermissionDenied())controller.requestAccessPermission()
                else if(status.step==AccessStep.READY)navigate("done")
                else if(status.step==AccessStep.AUTHORIZE)activity.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let(::launch)
                else {review=false;navigate(AccessGuide.firstPage(phase(),Build.VERSION.SDK_INT,prefs.getBoolean("completed",false),null))}
            GuideAction.FINISH->if(review)dismiss() else if(status.step==AccessStep.READY){dismiss();controller.refresh(network=false)}
                else {review=false;navigate(AccessGuide.firstPage(phase(),Build.VERSION.SDK_INT,false,null))}
            GuideAction.COMPUTER->launch(Intent(Intent.ACTION_VIEW,Uri.parse("https://shizuku.rikka.app/guide/setup/#start-by-connecting-to-a-computer")))
            GuideAction.NONE->Unit
        }
    }
    private fun maybeConfirmInstall() {
        if(confirmationTried||!dialog.isShowing||activity.isFinishing||activity.isDestroyed||dialog.window?.decorView?.hasWindowFocus()!=true)return
        val intent=installer.takeConfirmation()?:return;confirmationTried=true
        try{activity.startActivity(intent)}catch(_:Exception){installer.returnConfirmation(intent);message("Toque em Confirmar instalação para tentar abrir a janela do Android novamente.")}
    }
    /** One small snapshot of this launcher's own view, never another app's screen. */
    private fun blurredLauncher():Bitmap?=try {
        val source=activity.findViewById<View>(android.R.id.content)
        val ratio=minOf(1f,240f/source.width.coerceAtLeast(1))
        val w=(source.width*ratio).toInt().coerceAtLeast(1);val h=(source.height*ratio).toInt().coerceAtLeast(1)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        source.draw(Canvas(bitmap).apply {scale(ratio,ratio)})
        var input=IntArray(w*h);var output=IntArray(w*h);bitmap.getPixels(input,0,w,0,0,w,h)
        repeat(2){pass->
            for(y in 0 until h)for(x in 0 until w){
                var r=0;var g=0;var b=0
                for(k in -2..2){val pixel=if(pass==0)input[y*w+(x+k).coerceIn(0,w-1)]else input[(y+k).coerceIn(0,h-1)*w+x]
                    r+=Color.red(pixel);g+=Color.green(pixel);b+=Color.blue(pixel)}
                output[y*w+x]=Color.rgb(r/5,g/5,b/5)
            }
            val swap=input;input=output;output=swap
        }
        bitmap.setPixels(input,0,w,0,0,w,h);bitmap
    }catch(_:Exception){null}

    private class SwipeFrame(context:android.content.Context,private val move:(Int)->Unit):FrameLayout(context){
        private var downX=0f;private var downY=0f;private var swiping=false
        init {isClickable=true}
        override fun onInterceptTouchEvent(event:MotionEvent):Boolean {
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{downX=event.x;downY=event.y;swiping=false}
                MotionEvent.ACTION_MOVE->if(abs(event.x-downX)>24*resources.displayMetrics.density&&abs(event.x-downX)>abs(event.y-downY)*1.5f){swiping=true;return true}
            }
            return super.onInterceptTouchEvent(event)
        }
        override fun onTouchEvent(event:MotionEvent):Boolean {
            if(event.actionMasked==MotionEvent.ACTION_DOWN){downX=event.x;downY=event.y;swiping=false;return true}
            if(event.actionMasked==MotionEvent.ACTION_MOVE){
                if(abs(event.x-downX)>24*resources.displayMetrics.density&&abs(event.x-downX)>abs(event.y-downY)*1.5f)swiping=true
                return true
            }
            if(event.actionMasked==MotionEvent.ACTION_CANCEL){swiping=false;return true}
            if(event.actionMasked==MotionEvent.ACTION_UP&&swiping){
                if(abs(event.x-downX)>48*resources.displayMetrics.density)move(if(event.x<downX)1 else -1)
                swiping=false;performClick();return true
            }
            return swiping||super.onTouchEvent(event)
        }
        override fun performClick():Boolean{super.performClick();return true}
    }
}
