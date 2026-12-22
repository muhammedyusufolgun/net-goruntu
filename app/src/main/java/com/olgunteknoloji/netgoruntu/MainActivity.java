package com.olgunteknoloji.netgoruntu;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.content.pm.ActivityInfo;
import android.util.TypedValue;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    static final int OPEN=41,SAVE=42,SAVE_RECEIPT=43;
    static final int DARK=0xff0f2541,BLUE=0xff0284c7,INK=0xff24364a,MUTED=0xff64748b,BG=0xfff8fafc,BORDER=0xffdbe3ed,GREEN=0xffdcfce7,RED=0xffdc2626;
    static final ExecutorService SESSION_WORK=Executors.newSingleThreadExecutor();final ExecutorService work=SESSION_WORK;final Handler ui=new Handler(Looper.getMainLooper());
    final ComputeBackend.Control computeControl=new ComputeBackend.Control(this::deviceThermalStatus);
    FfEngine engine,previewEngine;EvidenceCase evidence;FfEngine.Meta meta;
    int frames,current,rotation,profiles,speedIndex,fpsIndex,computeMode=ComputeBackend.AUTO;boolean playRequested,timingResumePending;boolean loaded,busy,selectMask,maskPresentation,previewRunning,resetPreviewZoom,settingControls;volatile boolean destroyed;
    long revision,progressLast;RectF crop;Perspective perspective;File pendingReceipt;JSONObject pendingSaveDetails;final JSONObject[] preparedDetails=new JSONObject[4];final ArrayList<RectF> masks=new ArrayList<>();
    final LinkedHashMap<Button,Integer> profileButtons=new LinkedHashMap<>();
    final LinkedHashMap<Integer,Button> goalButtons=new LinkedHashMap<>();
    final LinkedHashMap<Integer,LinearLayout> goalPanels=new LinkedHashMap<>();
    final ArrayList<Button> blurButtons=new ArrayList<>(),diagonalButtons=new ArrayList<>(),windowButtons=new ArrayList<>(),pixelButtons=new ArrayList<>(),groupActions=new ArrayList<>(),restoreButtons=new ArrayList<>(),computeButtons=new ArrayList<>();
    int trackAnchor=-1;final ArrayList<Button> trackButtons=new ArrayList<>();int selectedGoal=AnalysisPreset.NONE;TextView goalStatus;Button manualGoal,resetFilterButton;
    final Runnable previewTask=this::runPreview;
    int filterResumeMs=-1;
    final Runnable filterRestart=this::restartFilteredPlayback;
    void restartFilteredPlayback(){int ms=filterResumeMs;filterResumeMs=-1;if(ms>=0&&loaded&&!busy&&!destroyed)prepareVideo(false,viewer.mode,ms);}
    void cancelFilterRestart(){filterResumeMs=-1;ui.removeCallbacks(filterRestart);}
    final Runnable timingRestart=()->{boolean pending=timingResumePending;timingResumePending=false;if(pending&&loaded&&!busy&&!destroyed)prepareVideo(false);};
    CompareView viewer;FrameLayout imagePanel;ZoomPlayer playback;LinearLayout rootLayout,fixedLayout,frameLayout;boolean fullscreen,playingDirect,directOriginalFailed;int oldOrientation,oldSystemUi;boolean oldWindowFullscreen;final LinkedHashMap<View,Integer> fullscreenHidden=new LinkedHashMap<>();Button returnFrame;MediaController media;LinearLayout playbackLabels;TextView playbackLeft,playbackRight;boolean videoVisible;int videoMode=1;SeekBar timeline,bright,contrast,gamma,sharp,noise;TextView position,state,percent,zoomLabel,region,progressLabel,effective,fpsLabel,timingLabel,comparisonInfo;
    ProgressBar progress;Button open,save,play,cancel,slowButton,fpsDown,fpsUp,originalMode,processedMode,compareMode,seekExact,prev,next,back,forward,chooseCrop,chooseMask,clearCrop,clearMasks,maskToggle,rotate,find,pixelView;
    // The worker owns these source/MP4 caches. The UI only receives immutable bitmap snapshots.
    final FfEngine.PreviewCache previewCache=new FfEngine.PreviewCache();
    EvidenceCase rawOwner,preparedOwner;int rawFrame=-1,deintFrame=-1,shownFrame=-1;
    Bitmap rawBitmap;File rawPng,deintPng,pendingSave,temporalRaw;EvidenceCase temporalOwner;String temporalKey="",temporalSummary="";final File[] preparedFiles=new File[4];final String[] preparedKeys={"","","",""};
    static final class Input {
        final EvidenceCase ec;final FfEngine.Meta md;final int frame,total,flags,rot,b,c,g,s,n,frameRate,computeMode;final double speed;final RectF crop;final Perspective perspective;final List<RectF> masks;final boolean presentation;
        Input(EvidenceCase ec,FfEngine.Meta md,int frame,int total,int flags,int rot,int b,int c,int g,int s,int n,RectF crop,List<RectF> masks,double speed,int frameRate,boolean presentation,Perspective perspective,int computeMode){
            this.computeMode=computeMode;this.perspective=perspective;this.speed=speed;this.frameRate=frameRate;this.presentation=presentation&&!masks.isEmpty();this.ec=ec;this.md=md;this.frame=frame;this.total=total;this.flags=flags;this.rot=rot;this.b=b;this.c=c;this.g=g;this.s=s;this.n=n;
            this.crop=crop==null?null:new RectF(crop);this.masks=new ArrayList<>();for(RectF m:masks)this.masks.add(new RectF(m));
        }
    }
    static final class Preview {Bitmap full,ref,processed;Recipe recipe;String temporalSummary="",quality="",plateQuality="";double pixelDiff=-1;}
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    GradientDrawable bg(int color,int border,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
    TextView text(String t,int size,int color,boolean strong){TextView v=new TextView(this);v.setText(t);v.setTextColor(color);v.setTextSize(size);if(strong)v.setTypeface(null,Typeface.BOLD);return v;}
    void add(LinearLayout parent,View child,int height){parent.addView(child,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
    void space(LinearLayout p,int h){add(p,new View(this),h);}
    LinearLayout card(){LinearLayout v=column();v.setPadding(dp(10),dp(10),dp(10),dp(10));v.setBackground(bg(Color.WHITE,BORDER,10));return v;}
    void title(LinearLayout p,String t){add(p,text(t,15,DARK,true),-2);space(p,5);}
    Button button(String label,boolean primary,Runnable action){
        Button v=new Button(this);v.setText(label);v.setTextSize(13);v.setAllCaps(false);v.setTextColor(primary?Color.WHITE:DARK);v.setTypeface(null,Typeface.BOLD);
        v.setMinimumHeight(0);v.setMinHeight(0);v.setPadding(dp(5),0,dp(5),0);v.setBackground(bg(primary?BLUE:0xffedf5fb,primary?0:0xffcddfeb,8));v.setOnClickListener(w->action.run());return v;
    }
    void equal(LinearLayout r,Button... buttons){for(int i=0;i<buttons.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(42),1);if(i>0)lp.leftMargin=dp(5);r.addView(buttons[i],lp);}}
    Button profile(String name,int flag){
        Button b=button(name,false,()->{if(!busy){profiles^=flag;if((flag&(AutoTune.HORIZONTAL|AutoTune.VERTICAL))!=0)profiles&=~(DetailMode.DIAG_DOWN|DetailMode.DIAG_UP);updateProfiles();if(flag==AutoTune.PLATE&&(profiles&flag)!=0&&loaded&&crop==null)findPlateCandidate();else requestPreview(false,true);}});profileButtons.put(b,flag);return b;
    }
    Button directionProfile(String label,int flag,String help){
        Button b=profile(label,flag);b.setContentDescription(label+". "+help);
        b.setOnLongClickListener(v->{Toast.makeText(this,help,Toast.LENGTH_LONG).show();return true;});return b;
    }
    void updateMaskControls(){
        boolean active=maskPresentation&&!masks.isEmpty();
        if(maskToggle!=null){maskToggle.setText("Sunum maskesi: "+(active?"Açık":"Kapalı"));maskToggle.setTextColor(active?Color.WHITE:DARK);maskToggle.setBackground(bg(active?0xff9a3412:0xffedf5fb,active?0:0xffcddfeb,8));}
        updateTrackButtons();if(region!=null)region.setText((trackAnchor>=0?"Takip: kare "+(trackAnchor+1)+" referans; Oynat/Kaydet uygulanır. ":"")+(crop!=null?"Seçili alan. ":"")+(perspective!=null?"Sabit perspektif etkin. ":"")+(masks.isEmpty()?"":masks.size()+" maske • "+(active?"Sunum kopyasında gizli":"Görüntüde uygulanmıyor")));
    }
    void selectedStyle(Button b,boolean yes){
        b.setSelected(yes);b.setTextColor(yes?Color.WHITE:DARK);
        b.setBackground(bg(yes?BLUE:0xffeff6fc,yes?BLUE:0xffcddfeb,8));
    }
    void updateProfiles(){
        for(Map.Entry<Button,Integer> it:profileButtons.entrySet())selectedStyle(it.getKey(),(profiles&it.getValue())!=0);
        for(Button b:windowButtons)b.setText("Kare sayısı: "+((profiles&TemporalFusion.ADAPTIVE)!=0?"Oto (5–15)":TemporalFusion.window(profiles)));
        for(Button b:diagonalButtons)b.setText(DetailMode.diagonal(profiles)==0?"Çapraz iz: Kapalı":DetailMode.directionLabel(profiles));
        for(Button b:restoreButtons){b.setText("Kurtarma: "+Restoration.label(profiles));selectedStyle(b,Restoration.mode(profiles)!=0);}
        for(Button b:computeButtons)b.setText("İşlemci: "+ComputeBackend.label(computeMode));
        for(Button b:blurButtons)b.setText("Bulanıklık: "+DetailMode.blurLabel(profiles));
        updateGoalState();
    }
    void updateGoalState(){
        for(Map.Entry<Integer,Button> it:goalButtons.entrySet())selectedStyle(it.getValue(),selectedGoal==it.getKey());
        for(Map.Entry<Integer,LinearLayout> it:goalPanels.entrySet())it.getValue().setVisibility(selectedGoal==it.getKey()?View.VISIBLE:View.GONE);
        if(manualGoal!=null){selectedStyle(manualGoal,selectedGoal==AnalysisPreset.MANUAL);manualGoal.setText(selectedGoal==AnalysisPreset.MANUAL?"Manuel filtreler açık":"Tüm filtreler / manuel");}
        if(goalStatus==null)return;
        AnalysisPreset preset=AnalysisPreset.of(selectedGoal);
        if(preset!=null&&bright!=null&&contrast!=null&&gamma!=null&&sharp!=null&&noise!=null){
            boolean exact=preset.matches(profiles,value(bright),value(contrast),value(gamma),value(sharp),value(noise));
            goalStatus.setText(exact?"Hazır profil etkin • Ayarlanabilir":"Özel ayar • Profili yeniden uygulamak için hedefe dokunun");
        }else if(selectedGoal==AnalysisPreset.MANUAL)goalStatus.setText("Manuel filtre seçimi • Mevcut ayarlar korundu");
        else goalStatus.setText("Hedef seçin; yeni profil önceki filtrelerin yerini alır.");
    }
    void applyGoal(int goal){
        if(busy)return;
        AnalysisPreset preset=AnalysisPreset.of(goal);
        selectedGoal=goal;
        if(preset==null){updateProfiles();return;}
        profiles=preset.apply(profiles);
        settingControls=true;
        try{
            bright.setProgress(100+preset.b);contrast.setProgress(100+preset.c);gamma.setProgress(100+preset.g);
            sharp.setProgress(100+preset.s);noise.setProgress(100+preset.n);
        }finally{settingControls=false;}
        updateProfiles();effective.setText(loaded?"Yeni profil hazırlanıyor…":"Dosya seçildiğinde uygulanacak.");if(goal==AnalysisPreset.PLATE&&loaded)findPlateCandidate();else requestPreview(false,true);
    }
    void changeBlur(){if(busy)return;if(!DetailMode.active(profiles))profiles|=AutoTune.DETAIL;profiles=DetailMode.nextBlur(profiles);updateProfiles();requestPreview(false,true);}
    void addFilterRow(LinearLayout panel,Button... buttons){LinearLayout r=row();equal(r,buttons);add(panel,r,-2);space(panel,5);}
    LinearLayout goalPanel(int goal,String label,String aim){
        LinearLayout p=column();title(p,label);add(p,text(aim,11,MUTED,false),-2);space(p,7);
        goalPanels.put(goal,p);p.setVisibility(View.GONE);return p;
    }
    Button goalButton(String label,int goal){
        Button b=button(label,false,()->applyGoal(goal));goalButtons.put(goal,b);
        b.setMaxLines(1);b.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,TypedValue.COMPLEX_UNIT_SP);return b;
    }
    Button multiButton(){
        Button b=profile("Çok kare",TemporalFusion.FLAG);
        b.setOnLongClickListener(v->{new AlertDialog.Builder(this).setTitle("Çok kare iyileştirme").setMessage("5, 9, 15 veya Oto (5–15) seçilebilir. Oto, yeterli nitelikli komşu kare yoksa arama penceresini büyütür. Daha büyük pencere belleği ve işlem süresini artırabilir. Yeterli kaynak örneği varsa ayrıntıları birleştirir. Plaka ve Yazı ile uygun küçük kaynaklarda 2× alt piksel çözümleme yapılır. Okunabilirlik garantisi değildir.").setPositiveButton("Tamam",null).show();return true;});
        return b;
    }
    void addWindow(LinearLayout p){
        Button b=button("Kare sayısı: 5",false,()->{if(busy)return;profiles=TemporalFusion.cycle(profiles)|TemporalFusion.FLAG;updateProfiles();requestPreview(false,true);});
        windowButtons.add(b);add(p,b,36);space(p,5);
    }
    Button trackButton(){
        Button b=groupAction("Hedef takibi: Kapalı",()->{
            if(!loaded||busy)return;
            if(trackAnchor>=0){trackAnchor=-1;updateMaskControls();requestPreview(false,true);return;}
            if(crop==null||shownFrame!=current){Toast.makeText(this,"Önce bu karede hedef alanı seçin ve önizlemenin tamamlanmasını bekleyin.",Toast.LENGTH_LONG).show();return;}
            if(maskPresentation){Toast.makeText(this,"Önce sunum maskesini kapatın.",Toast.LENGTH_LONG).show();return;}
            if(perspective!=null){Toast.makeText(this,"Takip için sabit perspektif düzeltmesini kaldırın.",Toast.LENGTH_LONG).show();return;}
            if(rawBitmap==null||crop.width()*rawBitmap.getWidth()<8||crop.height()*rawBitmap.getHeight()<8){Toast.makeText(this,"Takip için en az 8×8 kaynak piksel seçin.",Toast.LENGTH_LONG).show();return;}
            trackAnchor=current;updateMaskControls();requestPreview(false,true);
        });
        trackButtons.add(b);return b;
    }
    void updateTrackButtons(){
        for(Button b:trackButtons){selectedStyle(b,trackAnchor>=0);b.setText(trackAnchor>=0?"Hedef takibi: Açık":"Hedef takibi: Kapalı");}
    }
    void addRestoration(LinearLayout p){
        Button b=button("Kurtarma: Standart",false,()->{
            if(busy)return;
            profiles=Restoration.cycle(profiles);
            if(Restoration.mode(profiles)!=0)profiles|=AutoTune.DETAIL;
            updateProfiles();requestPreview(false,true);
        });
        b.setMaxLines(1);b.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,TypedValue.COMPLEX_UNIT_SP);
        b.setOnLongClickListener(v->{new AlertDialog.Builder(this).setTitle("Bulanıklık giderme yöntemi")
            .setMessage("Otomatik: küçük alanda Wiener ve Richardson–Lucy yöntemlerini kaynakla tutarlılık üzerinden karşılaştırır. Büyük alanda Wiener kullanır. Wiener: düzenlileştirilmiş frekans filtresi. Richardson–Lucy: yinelemeli bulanıklık giderme. 2× örnekleme dahil 300.000 işlenen pikseli aşan alanda otomatik Wiener kullanılır; geçiş durumu ekranda ve işlem kaydında gösterilir. Yöntemler plaka karakteri üretmez; sonuç bir tanıma doğrulaması değildir. Gerekirse daha küçük alan seçin veya Netlik değerini azaltın.")
            .setPositiveButton("Tamam",null).show();return true;});
        restoreButtons.add(b);add(p,b,38);space(p,5);
    }
    void addCompute(LinearLayout p){
        Button compute=button("İşlemci: Otomatik",false,()->{if(!busy){computeMode=ComputeBackend.cycle(computeMode);updateProfiles();requestPreview(false,true);}});
        compute.setMaxLines(1);compute.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,TypedValue.COMPLEX_UNIT_SP);
        compute.setOnLongClickListener(v->{new AlertDialog.Builder(this).setTitle("İşlemci seçimi")
            .setMessage("Otomatik, doğrulama ve termal durum izin verirse GPU kullanır; küçük alan ve uyumsuzlukta CPU kullanılır. Adli tekrar üretim için yalnız CPU veya GPU / Tam kontrol seçebilirsiniz. Yalnız optik kurtarmayı etkiler.")
            .setPositiveButton("Tamam",null).show();return true;});
        computeButtons.add(compute);add(p,compute,38);space(p,5);
    }
    void addDirection(LinearLayout p){
        addFilterRow(p,directionProfile("Yatay iz ↔",AutoTune.HORIZONTAL,"Sağa-sola uzayan hareket bulanıklığını azaltmayı dener."),
                directionProfile("Dikey iz ↕",AutoTune.VERTICAL,"Yukarı-aşağı uzayan hareket bulanıklığını azaltmayı dener."));
        Button diagonal=button("Çapraz iz: Kapalı",false,()->{if(busy)return;profiles=DetailMode.nextDiagonal(profiles)|AutoTune.DETAIL;updateProfiles();requestPreview(false,true);});diagonalButtons.add(diagonal);add(p,diagonal,36);
        add(p,text("Yön seçilmediyse kaynak kenarlarından tahmin edilir.",11,MUTED,false),-2);space(p,4);
        Button blur=button("Bulanıklık: Oto",false,this::changeBlur);blurButtons.add(blur);add(p,blur,38);space(p,5);
    }
    Button groupAction(String label,Runnable task){Button b=button(label,false,task);groupActions.add(b);return b;}
    Button makePixelButton(){
        Button b=button("Piksel görünümü",false,()->{
            if(!loaded||busy)return;viewer.setPixelMode(!viewer.pixelMode);updatePixelButtons();
            if(videoVisible)requestPreview(false,false);
        });pixelButtons.add(b);return b;
    }
    void updatePixelButtons(){for(Button b:pixelButtons){
        selectedStyle(b,viewer.pixelMode);b.setText(viewer.pixelMode?"Piksel görünümü: açık":"Piksel görünümü");
    }}
    LinearLayout buildGoals(){
        LinearLayout filters=card();title(filters,"İnceleme hedefi");
        addFilterRow(filters,goalButton("Netlik",AnalysisPreset.SHARPNESS),goalButton("Plaka",AnalysisPreset.PLATE),goalButton("Çözümleme",AnalysisPreset.ANALYSIS));
        goalStatus=text("Hedef seçin; yeni profil önceki filtrelerin yerini alır.",11,BLUE,true);add(filters,goalStatus,-2);space(filters,7);

        LinearLayout detail=goalPanel(AnalysisPreset.SHARPNESS,"Netlik","Hedef: Kenar ayrıntısı ve hareket bulanıklığı.");
        addFilterRow(detail,profile("Netlik",AutoTune.DETAIL),multiButton());addWindow(detail);addRestoration(detail);
        addDirection(detail);
        addFilterRow(detail,profile("Kontrast",AutoTune.CONTRAST),profile("Gürültü",AutoTune.DENOISE));
        Button detailPixel=makePixelButton();groupActions.add(detailPixel);
        addFilterRow(detail,groupAction("Net kareler",this::findSharp),detailPixel);
        add(filters,detail,-2);

        LinearLayout plate=goalPanel(AnalysisPreset.PLATE,"Plaka ve yazı inceleme","Plaka çözümle: alanı doğrulayın, en net komşu kare otomatik seçilsin.");
        addFilterRow(plate,profile("Plaka",AutoTune.PLATE),profile("Yazı",AutoTune.TEXT),profile("Netlik",AutoTune.DETAIL));
        addFilterRow(plate,multiButton(),profile("Gri ton",AutoTune.GRAY));addWindow(plate);addRestoration(plate);
        addDirection(plate);
        addFilterRow(plate,groupAction("Plaka çözümle",this::findPlateCandidate),groupAction("Alan seç",()->select(false)));
        addFilterRow(plate,groupAction("Net kareler",this::findSharp),groupAction("Perspektif",this::beginPerspective));
        Button pixel=makePixelButton();groupActions.add(pixel);add(plate,pixel,36);space(plate,5);add(plate,trackButton(),38);space(plate,5);
        add(filters,plate,-2);

        LinearLayout analysis=goalPanel(AnalysisPreset.ANALYSIS,"Genel çözümleme","Hedef: Sahne, kişi, araç ve düşük ışık ayrıntıları.");
        addFilterRow(analysis,profile("Otomatik",AutoTune.AUTO),profile("Kişi",AutoTune.PERSON),profile("Araç",AutoTune.VEHICLE));
        addFilterRow(analysis,profile("Gece",AutoTune.NIGHT),profile("Kontrast",AutoTune.CONTRAST),profile("Gürültü",AutoTune.DENOISE));
        addFilterRow(analysis,profile("Gri ton",AutoTune.GRAY),profile("Normalize",AutoTune.NORMALIZE),profile("Deinterlace",AutoTune.DEINTERLACE));
        addFilterRow(analysis,profile("Netlik",AutoTune.DETAIL),multiButton());addWindow(analysis);addRestoration(analysis);
        addFilterRow(analysis,groupAction("Kareye git",this::seekExact),groupAction("Net kareler",this::findSharp));
        add(filters,analysis,-2);

        manualGoal=button("Tüm filtreler / manuel",false,()->applyGoal(AnalysisPreset.MANUAL));add(filters,manualGoal,38);space(filters,5);
        LinearLayout manual=goalPanel(AnalysisPreset.MANUAL,"Manuel filtreler","Filtreleri bağımsız olarak açın veya kapatın.");
        title(manual,"Ayrıntı ve hareket");
        addFilterRow(manual,profile("Netlik",AutoTune.DETAIL),multiButton());addWindow(manual);addRestoration(manual);
        addDirection(manual);
        title(manual,"İncelenecek hedef");
        addFilterRow(manual,profile("Otomatik",AutoTune.AUTO),profile("Plaka",AutoTune.PLATE),profile("Yazı",AutoTune.TEXT));
        addFilterRow(manual,profile("Kişi",AutoTune.PERSON),profile("Araç",AutoTune.VEHICLE));
        title(manual,"Işık, renk ve kaynak");
        addFilterRow(manual,profile("Gece",AutoTune.NIGHT),profile("Kontrast",AutoTune.CONTRAST),profile("Gürültü",AutoTune.DENOISE));
        addFilterRow(manual,profile("Gri ton",AutoTune.GRAY),profile("Normalize",AutoTune.NORMALIZE),profile("Deinterlace",AutoTune.DEINTERLACE));
        addCompute(manual);add(filters,manual,-2);
        effective=text("Filtre yok",11,MUTED,false);add(filters,effective,-2);space(filters,5);
        resetFilterButton=button("Filtreleri sıfırla",false,this::resetFilters);add(filters,resetFilterButton,38);
        return filters;
    }
    LinearLayout buildTiming(){
        LinearLayout timing=card();title(timing,"Oynatma ve kare hızı");
        slowButton=button("Yavaşlat 1,00×",false,this::cycleSpeed);slowButton.setMaxLines(1);
        slowButton.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,TypedValue.COMPLEX_UNIT_SP);add(timing,slowButton,38);space(timing,5);
        LinearLayout cadence=row();fpsDown=button("Kare -",false,()->changeFps(-1));fpsUp=button("Kare +",false,()->changeFps(1));
        cadence.addView(fpsDown,new LinearLayout.LayoutParams(dp(76),dp(36)));fpsLabel=text("Kaynak",13,DARK,true);fpsLabel.setGravity(Gravity.CENTER);
        cadence.addView(fpsLabel,new LinearLayout.LayoutParams(0,dp(36),1));cadence.addView(fpsUp,new LinearLayout.LayoutParams(dp(76),dp(36)));add(timing,cadence,-2);
        timingLabel=text("",11,MUTED,false);timingLabel.setGravity(Gravity.CENTER);add(timing,timingLabel,-2);updateTimingControls();return timing;
    }
    double selectedSpeed(){return PlaybackTiming.SPEEDS[speedIndex];}
    int selectedFps(){return PlaybackTiming.RATES[fpsIndex];}
    void cancelTimingRestart(){timingResumePending=false;ui.removeCallbacks(timingRestart);}
    void timingChanged(){
        scheduleCheckpoint();
        boolean resume=videoVisible||timingResumePending;
        if(speedIndex==0)profiles&=~AutoTune.SLOW;else profiles|=AutoTune.SLOW;
        updateTimingControls();requestPreview(false,false);
        if(resume&&loaded&&!busy){timingResumePending=true;ui.postDelayed(timingRestart,500);}
    }
    void cycleSpeed(){if(!busy){speedIndex=(speedIndex+1)%PlaybackTiming.SPEEDS.length;timingChanged();}}
    void changeFps(int delta){if(!busy){fpsIndex=(fpsIndex+delta+PlaybackTiming.RATES.length)%PlaybackTiming.RATES.length;timingChanged();}}
    void updateTimingControls(){
        if(slowButton==null)return;boolean slow=speedIndex!=0;
        slowButton.setText("Yavaşlat "+PlaybackTiming.speedLabel(selectedSpeed()));slowButton.setSelected(slow);
        slowButton.setTextColor(slow?Color.WHITE:DARK);slowButton.setBackgroundTintList(null);slowButton.setBackground(bg(slow?BLUE:0xffeff6fc,slow?BLUE:0xffcddfeb,8));
        double source=meta!=null&&Double.isFinite(meta.fps)&&meta.fps>0?meta.fps:0;
        fpsLabel.setText(selectedFps()==0?(source>0?"Kaynak ("+String.format(Locale.US,"%.2f",source).replace('.',',')+")":"Kaynak") : selectedFps()+" kare/sn");
        double effective=selectedFps()>0?selectedFps()*selectedSpeed():source*selectedSpeed();
        timingLabel.setText(effective>0?String.format(Locale.US,"Oynatma: %s%.2f kare/sn • %s",selectedFps()==0?"≈ ":"",effective,PlaybackTiming.speedLabel(selectedSpeed())).replace('.',','):"Oynatma: "+PlaybackTiming.speedLabel(selectedSpeed()));
    }
    void updateModeButtons(){
        Button[] modes={originalMode,processedMode,compareMode};
        for(int m=0;m<modes.length;m++){Button b=modes[m];boolean active=viewer.mode==m;b.setSelected(active);b.setTextColor(active?Color.WHITE:DARK);b.setBackground(bg(active?BLUE:0xffedf5fb,active?BLUE:0xffcddfeb,8));}
    }
    void setViewMode(int mode){viewer.setMode(mode);updateModeButtons();scheduleCheckpoint();}
    void selectMode(int mode){
        if(busy)return;cancelFilterRestart();
        boolean wasPlaying=videoVisible;int resume=wasPlaying?playback.getCurrentPosition():0;
        if(wasPlaying&&videoMode==mode)return;
        setViewMode(mode);
        if(wasPlaying)prepareVideo(false,mode,resume);
    }
    int viewHeight(){int h=getResources().getConfiguration().screenHeightDp;return dp(Math.max(86,Math.min(250,Math.round(h*(h<470?.29f:.34f)))));}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);engine=new FfEngine(this,AndroidGpu::open,computeControl);previewEngine=new FfEngine(this,AndroidGpu::open,computeControl);build();controls();initializeSessionStorage();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);imagePanel.getLayoutParams().height=fullscreen?-1:viewHeight();imagePanel.requestLayout();}
    void build(){
        LinearLayout root=rootLayout=column();root.setBackgroundColor(BG);setContentView(root);
        LinearLayout header=column();header.setBackgroundColor(DARK);header.setPadding(dp(12),dp(9),dp(12),dp(8));
        TextView heading=text("NET GÖRÜNTÜ",21,Color.WHITE,true);heading.setGravity(Gravity.CENTER);add(header,heading,-2);
        TextView subtitle=text("Video Çözümleyici",12,0xffb6d8f3,false);subtitle.setGravity(Gravity.CENTER);add(header,subtitle,-2);add(root,header,-2);

        // This panel never belongs to the scroll view: the video frame stays visible.
        LinearLayout fixed=fixedLayout=column();fixed.setPadding(dp(9),dp(8),dp(9),dp(3));
        LinearLayout actions=row();
        open=button("Dosya Seç",true,this::pick);open.setOnLongClickListener(v->{sessionMenu();return true;});open.setContentDescription("Dosya Seç. Saklanan inceleme için uzun basın.");open.setTextColor(0xff3b2268);open.setBackground(bg(0xffd3baf4,0xffb59cde,8));
        play=button("Oynat",true,()->prepareVideo(false));play.setBackground(bg(0xff15803d,0,8));
        save=button("Kaydet",true,this::chooseSave);save.setBackground(bg(RED,0,8));save.setOnLongClickListener(v->{exportLastReceipt();return true;});
        Button[] mainButtons={open,play,save};
        for(int i=0;i<mainButtons.length;i++){Button b=mainButtons[i];b.setSingleLine(true);b.setHorizontallyScrolling(false);b.setMaxLines(1);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(3),0,dp(3),0);b.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,TypedValue.COMPLEX_UNIT_SP);b.setBackgroundTintList(null);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(42),1f);if(i>0)lp.leftMargin=dp(4);actions.addView(b,lp);}
        add(fixed,actions,-2);space(fixed,6);
        LinearLayout frame=frameLayout=card();LinearLayout top=row();top.addView(text("Kare inceleme",15,DARK,true),new LinearLayout.LayoutParams(0,-2,1));zoomLabel=text("100%",12,BLUE,true);top.addView(zoomLabel);add(frame,top,-2);space(frame,4);
        viewer=new CompareView(this);viewer.listener=new CompareView.Listener(){
            public void zoomChanged(float z){zoomLabel.setText(Math.round(z*100)+"%");}
            public void perspective(float[] q){if(!loaded||busy)return;try{perspective=new Perspective(q);updateMaskControls();requestPreview(true,true);}catch(IllegalArgumentException e){Toast.makeText(MainActivity.this,e.getMessage(),Toast.LENGTH_LONG).show();}}
            public void region(RectF r){if(!loaded||busy)return;boolean runPlate=plateManualPending&&!selectMask;plateManualPending=false;if(selectMask){masks.add(new RectF(r));maskPresentation=false;}else{crop=new RectF(r);perspective=null;trackAnchor=-1;}selectMask=false;updateMaskControls();if(runPlate)beginPlateRanking();else requestPreview(true,true);}
        };
        imagePanel=new FrameLayout(this);imagePanel.setBackgroundColor(0xff0e1d30);
        playback=new ZoomPlayer(this);imagePanel.addView(playback,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        imagePanel.addView(viewer,new FrameLayout.LayoutParams(-1,-1));
        playback.listener=new ZoomPlayer.Listener(){
            public void playing(boolean yes){updatePlayColor(yes);}
            public void viewport(Viewport v){viewer.applyViewport(v);}
            public void tap(){if(videoVisible){media.show(3000);}}
            public void doubleTap(){if(videoVisible)toggleFullscreen();}
            public void complete(){if(videoVisible){stopPlayback();requestPreview(false,false);}}
            public void error(String message){
                if(!videoVisible)return;
                boolean fallback=playingDirect;stopPlayback();
                if(fallback){directOriginalFailed=true;prepareVideo(false,0,0);}
                else{Toast.makeText(MainActivity.this,message+" İşlenmiş videoyu Kaydet ile dışa aktarabilirsiniz.",Toast.LENGTH_LONG).show();requestPreview(false,false);}
            }
        };
        playbackLabels=row();playbackLabels.setBackgroundColor(0xbb0f2541);playbackLabels.setVisibility(View.GONE);
        playbackLeft=text("İŞLENMİŞ",11,Color.WHITE,true);playbackLeft.setGravity(Gravity.CENTER);playbackLabels.addView(playbackLeft,new LinearLayout.LayoutParams(0,-1,1));
        playbackRight=text("İŞLENMİŞ",11,Color.WHITE,true);playbackRight.setGravity(Gravity.CENTER);playbackLabels.addView(playbackRight,new LinearLayout.LayoutParams(0,-1,1));playbackRight.setVisibility(View.GONE);
        imagePanel.addView(playbackLabels,new FrameLayout.LayoutParams(-1,dp(24),Gravity.TOP));
        returnFrame=button("Kareye dön",false,()->requestPreview(false,false));returnFrame.setVisibility(View.GONE);
        FrameLayout.LayoutParams returnLp=new FrameLayout.LayoutParams(dp(105),dp(34),Gravity.BOTTOM|Gravity.END);returnLp.setMargins(dp(4),dp(4),dp(4),dp(4));imagePanel.addView(returnFrame,returnLp);
        media=new MediaController(this);media.setAnchorView(imagePanel);media.setMediaPlayer(playback);media.setEnabled(true);
        frame.addView(imagePanel,new LinearLayout.LayoutParams(-1,viewHeight()));
        position=text("Kare: —",12,DARK,true);position.setMaxLines(1);position.setEllipsize(android.text.TextUtils.TruncateAt.END);add(frame,position,22);
        comparisonInfo=text("",11,MUTED,false);comparisonInfo.setMaxLines(2);comparisonInfo.setMinLines(2);comparisonInfo.setVisibility(View.GONE);add(frame,comparisonInfo,-2);
        LinearLayout status=row();progressLabel=text("Dosya seçin",11,MUTED,true);progressLabel.setSingleLine(true);progressLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);status.addView(progressLabel,new LinearLayout.LayoutParams(0,-2,1));
        percent=text("",11,BLUE,true);status.addView(percent);cancel=button("İptal",false,()->{if(busy){engine.cancel();playRequested=false;refreshPlayAppearance();progressLabel.setText("İptal ediliyor…");}});
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(57),dp(27));cp.leftMargin=dp(4);status.addView(cancel,cp);add(frame,status,28);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setProgress(0);add(frame,progress,4);add(fixed,frame,-2);add(root,fixed,-2);

        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout main=column();main.setPadding(dp(9),dp(4),dp(9),dp(8));scroll.addView(main);
        LinearLayout nav=card();timeline=new SeekBar(this);timeline.setMax(0);timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){if(user&&loaded&&!busy){current=n;updateFrameText();requestPreview(false,false);}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){if(loaded&&!busy)requestPreview(false,false);}
        });add(nav,timeline,32);LinearLayout n=row();back=button("−10",false,()->move(-10));prev=button("◀ Kare",false,()->move(-1));next=button("Kare ▶",false,()->move(1));forward=button("+10",false,()->move(10));equal(n,back,prev,next,forward);add(nav,n,-2);space(nav,5);
        LinearLayout modes=row();originalMode=button("Orijinal",false,()->selectMode(0));processedMode=button("İşlenmiş",false,()->selectMode(1));compareMode=button("Karşılaştır",false,()->selectMode(2));equal(modes,originalMode,processedMode,compareMode);add(nav,modes,-2);updateModeButtons();space(nav,5);
        LinearLayout extra=row();seekExact=button("Kareye git",false,this::seekExact);find=button("Net kareler",false,this::findSharp);equal(extra,seekExact,find);add(nav,extra,-2);space(nav,5);
        pixelView=makePixelButton();add(nav,pixelView,36);add(main,nav,-2);space(main,6);
        add(main,buildGoals(),-2);space(main,6);
        add(main,buildTiming(),-2);space(main,6);

        LinearLayout zoom=card();title(zoom,"Alan ve yakınlaştırma");LinearLayout z=row();Button zoomOut=button("Uzaklaştır -",false,()->changeZoom(1/1.5f)),zoomIn=button("Yakınlaştır +",false,()->changeZoom(1.5f)),fit=button("Sığdır",false,()->changeZoom(0));for(Button b:new Button[]{zoomOut,zoomIn,fit}){b.setMaxLines(1);b.setHorizontallyScrolling(false);b.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,TypedValue.COMPLEX_UNIT_SP);}equal(z,zoomOut,zoomIn,fit);add(zoom,z,-2);space(zoom,5);
        LinearLayout selections=row();chooseCrop=button("Alan seç",false,()->select(false));chooseMask=button("Maske seç",false,()->select(true));rotate=button("90° döndür",false,()->{if(loaded&&!busy){rotation=(rotation+90)%360;requestPreview(true,true);}});equal(selections,chooseCrop,chooseMask,rotate);add(zoom,selections,-2);space(zoom,5);
        LinearLayout clearing=row();clearCrop=button("Kırpmayı kaldır",false,()->{crop=null;perspective=null;trackAnchor=-1;viewer.cancelPerspective();updateMaskControls();requestPreview(true,true);});clearMasks=button("Maskeleri kaldır",false,()->{masks.clear();maskPresentation=false;updateMaskControls();requestPreview(true,true);});equal(clearing,clearCrop,clearMasks);add(zoom,clearing,-2);
        space(zoom,5);add(zoom,trackButton(),39);space(zoom,5);
        maskToggle=button("Sunum maskesi: Kapalı",false,()->{
            if(!loaded||busy)return;
            if(masks.isEmpty()){Toast.makeText(this,"Önce Maske seç ile gizlenecek bölgeyi tanımlayın.",Toast.LENGTH_SHORT).show();return;}
            if(!maskPresentation&&trackAnchor>=0){Toast.makeText(this,"Sunum maskesi için önce hedef takibini kapatın.",Toast.LENGTH_LONG).show();return;}
            maskPresentation=!maskPresentation;updateMaskControls();requestPreview(false,true);
        });add(zoom,maskToggle,39);
        region=text("",11,MUTED,false);add(zoom,region,-2);updateMaskControls();add(main,zoom,-2);space(main,6);
        LinearLayout fine=card();title(fine,"Canlı ince ayar");add(fine,text("Değerler seçili profilin üzerine eklenen düzeltmelerdir.",11,MUTED,false),-2);space(fine,5);bright=slider(fine,"Parlaklık");contrast=slider(fine,"Kontrast");gamma=slider(fine,"Gama / gölgeler");sharp=slider(fine,"Netlik");noise=slider(fine,"Gürültü azaltma");state=text("",11,MUTED,false);add(fine,state,-2);add(main,fine,-2);updateProfiles();updatePixelButtons();
        TextView foot=text("Muhammed Yusuf OLGUN",12,0xff8a95a3,false);foot.setGravity(Gravity.CENTER);foot.setBackgroundColor(0xfff1f3f5);add(root,foot,30);
    }
    SeekBar slider(LinearLayout p,String label){
        LinearLayout line=row();line.addView(text(label,13,INK,true),new LinearLayout.LayoutParams(0,-2,1));TextView value=text("0",13,BLUE,true);line.addView(value);add(p,line,-2);
        SeekBar s=new SeekBar(this);s.setMax(200);s.setProgress(100);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){int v=n-100;value.setText(v>0?"+"+v:Integer.toString(v));if(user&&!settingControls){updateGoalState();requestPreview(false,true);}}
            public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){if(!settingControls)requestPreview(false,true);}
        });add(p,s,34);return s;
    }
    int value(SeekBar s){return s.getProgress()-100;}
    void resetFilters(){if(busy)return;profiles=AnalysisPreset.clear(profiles);selectedGoal=AnalysisPreset.NONE;settingControls=true;
        try{for(SeekBar s:new SeekBar[]{bright,contrast,gamma,sharp,noise})s.setProgress(100);}finally{settingControls=false;}
        effective.setText("Filtre yok");updateProfiles();requestPreview(false,true);
    }
    Input snapshot(){return new Input(evidence,meta,current,frames,profiles|(trackAnchor>=0?TargetTrack.FLAG:0),rotation,value(bright),value(contrast),value(gamma),value(sharp),value(noise),crop,masks,selectedSpeed(),selectedFps(),maskPresentation,perspective,computeMode);}
    void controls(){
        boolean ok=loaded&&!busy;for(Button b:new Button[]{play,save,seekExact,prev,next,back,forward,chooseCrop,chooseMask,clearCrop,clearMasks,rotate,find,originalMode,processedMode,compareMode,pixelView}){b.setEnabled(ok);b.setAlpha(ok?1:.45f);}
        for(Button b:new Button[]{open}){b.setEnabled(!busy);b.setAlpha(busy?.45f:1);}cancel.setEnabled(busy);cancel.setVisibility(busy?View.VISIBLE:View.INVISIBLE);timeline.setEnabled(ok);
        for(SeekBar s:new SeekBar[]{bright,contrast,gamma,sharp,noise})s.setEnabled(!busy);
        for(Button b:profileButtons.keySet()){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:new Button[]{slowButton,fpsDown,fpsUp,manualGoal,resetFilterButton}){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:goalButtons.values()){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:windowButtons){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:diagonalButtons){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:computeButtons){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:restoreButtons){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:blurButtons){b.setEnabled(!busy);b.setAlpha(busy?.55f:1);}
        for(Button b:groupActions){b.setEnabled(ok);b.setAlpha(ok?1:.45f);}
        refreshPlayAppearance();
    }
    int deviceThermalStatus(){
        if(Build.VERSION.SDK_INT<29)return ComputeBackend.THERMAL_UNKNOWN;
        android.os.PowerManager pm=(android.os.PowerManager)getSystemService(Context.POWER_SERVICE);
        return pm==null?ComputeBackend.THERMAL_UNKNOWN:pm.getCurrentThermalStatus();
    }
    void start(String name){
        cancelTimingRestart();cancelFilterRestart();viewer.cancelPerspective();stopPlayback();playRequested=false;revision++;ui.removeCallbacks(previewTask);previewEngine.cancel();engine.begin();busy=true;progressLast=0;progress.setIndeterminate(true);percent.setText("…");progressLabel.setText(name);controls();
    }
    void report(double fraction,String label){
        long now=SystemClock.elapsedRealtime();if(now-progressLast<90&&fraction<.999)return;progressLast=now;
        postUi(()->{if(!busy)return;progressLabel.setText(label);if(fraction<0||!Double.isFinite(fraction)){progress.setIndeterminate(true);percent.setText("—");}else{int n=(int)Math.max(0,Math.min(100,Math.round(fraction*100)));progress.setIndeterminate(false);progress.setProgress(n);percent.setText(n+"%");}});
    }
    void finish(String label){busy=false;progress.setIndeterminate(false);progress.setProgress(100);percent.setText("100%");progressLabel.setText(label);controls();}
    void fail(Exception e){playRequested=false;busy=false;progress.setIndeterminate(false);progress.setProgress(0);percent.setText("");progressLabel.setText("İşlem tamamlanamadı");controls();state.setText(e.getMessage()==null?"İşlem hatası":e.getMessage());if(!destroyed)new AlertDialog.Builder(this).setTitle("İşlem tamamlanamadı").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("Tamam",null).show();}
    void pick(){if(busy)return;Intent in=new Intent(Intent.ACTION_OPEN_DOCUMENT);in.setType("*/*");in.addCategory(Intent.CATEGORY_OPENABLE);in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivityForResult(in,OPEN);}
    @Override protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);
        if(code!=RESULT_OK||data==null||data.getData()==null){if(req==SAVE){pendingSave=null;pendingSaveDetails=null;}if(req==SAVE_RECEIPT)pendingReceipt=null;return;}
        if(req==OPEN)load(data.getData());else if(req==SAVE&&pendingSave!=null){File file=pendingSave;JSONObject details=pendingSaveDetails;pendingSave=null;pendingSaveDetails=null;savePrepared(data.getData(),file,details);}else if(req==SAVE_RECEIPT&&pendingReceipt!=null){File file=pendingReceipt;pendingReceipt=null;saveReceiptTo(data.getData(),file);}
    }
    void load(Uri uri){
        if(busy)return;start("Dosya içeri alınıyor…");
        work.execute(()->{EvidenceCase next=null;try{
            String name="video";long bytes=-1;try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()){name=c.getString(0);if(!c.isNull(1))bytes=c.getLong(1);}}catch(Exception ignored){}if(name==null)name="video";
            next=new EvidenceCase(this,name,"Belirtilmedi",false);
            next.copyImport(uri,bytes,engine,(f,l)->report(f<0?-1:f*.30,l));completeImport(next);next=null;
        }catch(Exception|OutOfMemoryError e){discardImport(next);postUi(()->{if(engine.cancelled)finish("Dosya aktarımı iptal edildi");else fail(e instanceof Exception?(Exception)e:new IOException("Cihaz bellek sınırı aşıldı."));if(loaded)requestPreview(false,false);});}});
    }
    void discardImport(EvidenceCase next){if(next!=null&&next!=evidence)try{removeTree(next.dir);}catch(IOException ignored){}}
    void completeImport(EvidenceCase next)throws Exception{
        long begin=SystemClock.elapsedRealtime();report(.31,"Video bilgisi okunuyor");engine.version(next.engineVersion,next.diagnostic);
        FfEngine.Meta md=engine.probe(next.source,next.name,next.metadata,next.diagnostic);
        int n=engine.index(next.source,md,next.indexBin,next.indexTsv,next.diagnostic,(f,l)->report(f<0?-1:.35+.60*f,l));
        long prepareMs=SystemClock.elapsedRealtime()-begin;next.append("FRAME_INDEX_CREATED",new JSONObject().put("decoded_frames",n).put("probe_and_index_elapsed_ms",prepareMs));engine.check();
        // Persist the signed checkpoint before replacing the previous local session.
        // Never replace a recoverable session on failed import.
        next.persistSession(md,n,engine);engine.check();
        String previousId=getPreferences(MODE_PRIVATE).getString("resume_case","");
        if(!getPreferences(MODE_PRIVATE).edit().putString("resume_case",next.id).commit())throw new IOException("Oturum başvurusu saklanamadı.");
        publishSession(next,md,n,null,false);
        if(!previousId.isEmpty()&&!previousId.equals(next.id))try{removeTree(EvidenceCase.caseDirectory(this,previousId));}catch(IOException ignored){}
    }
    void publishSession(EvidenceCase next,FfEngine.Meta md,int n,JSONObject saved,boolean recovered){
        evidence=next;meta=md;rawOwner=null;rawBitmap=null;rawFrame=-1;deintFrame=-1;preparedOwner=null;temporalOwner=null;temporalKey="";temporalRaw=null;Arrays.fill(preparedFiles,null);Arrays.fill(preparedKeys,"");Arrays.fill(preparedDetails,null);
        postUi(()->{
            directOriginalFailed=false;loaded=true;frames=n;current=0;shownFrame=-1;trackAnchor=-1;crop=null;perspective=null;rotation=0;selectMask=false;viewer.cancelPerspective();viewer.selecting=false;masks.clear();maskPresentation=false;
            comparisonInfo.setVisibility(View.GONE);state.setText("");viewer.setImages(null,null,true);
            if(recovered){profiles=0;selectedGoal=AnalysisPreset.NONE;speedIndex=fpsIndex=0;computeMode=ComputeBackend.AUTO;settingControls=true;try{for(SeekBar bar:new SeekBar[]{bright,contrast,gamma,sharp,noise})bar.setProgress(100);}finally{settingControls=false;}if(saved!=null)restoreSettings(saved,n);}
            timeline.setMax(n-1);timeline.setProgress(current);updateMaskControls();updateProfiles();updateFrameText();finish(recovered?"Önceki inceleme doğrulandı":"Video hazır");updateTimingControls();
            if(recovered&&saved!=null)setViewMode(clamp(saved.optInt("mode",0),0,2));
            else if((profiles&~AutoTune.SLOW)==0&&value(bright)==0&&value(contrast)==0&&value(gamma)==0&&value(sharp)==0&&value(noise)==0)setViewMode(0);
            else setViewMode(1);
            requestPreview(true,false);
        });
    }
    static int clamp(int v,int lo,int hi){return Math.min(hi,Math.max(lo,v));}
    static RectF sessionRect(JSONObject r)throws Exception{
        if(r==null)return null;
        float l=(float)r.getDouble("left"),t=(float)r.getDouble("top"),rr=(float)r.getDouble("right"),b=(float)r.getDouble("bottom");
        if(!Float.isFinite(l)||!Float.isFinite(t)||!Float.isFinite(rr)||!Float.isFinite(b)||l<0||t<0||rr>1||b>1||rr<=l||b<=t)throw new IOException("Saklanan alan geçersiz.");
        return new RectF(l,t,rr,b);
    }
    void restoreSettings(JSONObject s,int n){
        current=clamp(s.optInt("frame",0),0,n-1);profiles=s.optInt("profiles",0);selectedGoal=clamp(s.optInt("goal",0),0,AnalysisPreset.MANUAL);
        rotation=clamp(s.optInt("rotation",0)/90,0,3)*90;speedIndex=clamp(s.optInt("speed",0),0,PlaybackTiming.SPEEDS.length-1);fpsIndex=clamp(s.optInt("fps",0),0,PlaybackTiming.RATES.length-1);
        computeMode=clamp(s.optInt("compute",ComputeBackend.AUTO),ComputeBackend.AUTO,ComputeBackend.GPU_FULL);
        settingControls=true;try{String[] keys={"brightness","contrast","gamma","sharpness","noise"};SeekBar[] bars={bright,contrast,gamma,sharp,noise};for(int i=0;i<bars.length;i++)bars[i].setProgress(clamp(s.optInt(keys[i],0),-100,100)+100);}finally{settingControls=false;}
        try{crop=sessionRect(s.optJSONObject("crop"));JSONArray a=s.optJSONArray("masks");if(a!=null&&a.length()<=256)for(int i=0;i<a.length();i++)masks.add(sessionRect(a.getJSONObject(i)));
            JSONArray p=s.optJSONArray("perspective");if(p!=null&&p.length()==8&&crop!=null){float[] pts=new float[8];for(int i=0;i<8;i++)pts[i]=(float)p.getDouble(i);perspective=new Perspective(pts);}
            maskPresentation=s.optBoolean("presentation",false)&&!masks.isEmpty();
            trackAnchor=crop!=null&&!maskPresentation&&s.optInt("track_anchor",-1)==current?current:-1;
        }catch(Exception invalid){crop=null;perspective=null;masks.clear();maskPresentation=false;trackAnchor=-1;}
    }
    final Runnable checkpointTask=this::checkpointNow;
    void scheduleCheckpoint(){if(!loaded||destroyed)return;ui.removeCallbacks(checkpointTask);ui.postDelayed(checkpointTask,300);}
    void checkpointNow(){
        if(!loaded||destroyed||evidence==null)return;final EvidenceCase e=evidence;
        try{
            JSONObject data=new JSONObject().put("frame",current).put("profiles",profiles).put("goal",selectedGoal).put("rotation",rotation).put("speed",speedIndex).put("fps",fpsIndex).put("compute",computeMode).put("mode",viewer.mode)
                .put("brightness",value(bright)).put("contrast",value(contrast)).put("gamma",value(gamma)).put("sharpness",value(sharp)).put("noise",value(noise)).put("presentation",maskPresentation).put("track_anchor",trackAnchor);
            if(crop!=null)data.put("crop",Recipe.rectJson(crop));if(perspective!=null)data.put("perspective",perspective.json());
            JSONArray m=new JSONArray();for(RectF bounds:masks)m.put(Recipe.rectJson(bounds));data.put("masks",m);
            work.execute(()->{try{if(evidence==e&&e.dir.isDirectory())e.saveSettings(data);}catch(Exception ex){postUi(()->Toast.makeText(this,"Son oturum ayarları saklanamadı.",Toast.LENGTH_SHORT).show());}});
        }catch(Exception ignored){}
    }
    // Startup remains ready for a new file. Saved sessions are accessible only on explicit long press.
    void initializeSessionStorage(){
        String id=getPreferences(MODE_PRIVATE).getString("resume_case","");
        work.execute(()->cleanupOrphans(id));
    }
    void showSavedSessionMenu(String id){
        new AlertDialog.Builder(this).setTitle("Yerel inceleme")
            .setItems(new String[]{"Saklanan incelemeyi aç","Yerel kopyayı sil"},(d,w)->{
                if(w==0)resumeSaved(id);else confirmDeleteSession(id);
            }).setNegativeButton("Kapat",null).show();
    }
    void cleanupOrphans(String active){
        File root=new File(getFilesDir(),"cases");File[] list=root.listFiles();if(list==null)return;
        boolean committed=false;try{committed=!active.isEmpty()&&new File(EvidenceCase.caseDirectory(this,active),EvidenceCase.SESSION).isFile();}catch(IOException ignored){}
        for(File f:list)try{if(!f.getName().equals(active)&&!java.nio.file.Files.isSymbolicLink(f.toPath())&&f.getCanonicalFile().equals(EvidenceCase.caseDirectory(this,f.getName()))&&(committed||!new File(f,EvidenceCase.SESSION).isFile()))removeTree(f);}catch(IOException ignored){}
    }
    void resumeSaved(String id){
        if(busy||loaded)return;start("Oturum doğrulanıyor…");
        work.execute(()->{try{EvidenceCase.Recovered saved=EvidenceCase.recover(this,id,engine,this::report);engine.check();publishSession(saved.evidence,saved.meta,saved.frames,saved.settings,true);}
        catch(Exception|OutOfMemoryError ex){postUi(()->fail(ex instanceof Exception?(Exception)ex:new IOException("Oturum için cihaz belleği yetersiz.")));}});
    }
    void sessionMenu(){
        if(busy)return;String id=getPreferences(MODE_PRIVATE).getString("resume_case","");
        if(id.isEmpty()){Toast.makeText(this,"Saklanan inceleme yok.",Toast.LENGTH_SHORT).show();return;}
        if(!loaded){showSavedSessionMenu(id);return;}confirmDeleteSession(id);
    }
    void confirmDeleteSession(String id){
        if(busy)return;new AlertDialog.Builder(this).setTitle("İncelemeyi kapat ve sil").setMessage("Yalnızca uygulamanın yerel çalışma kopyası, ayarları ve geçici çıktıları silinir. Orijinal dosya ve önceden dışa aktarılan doğrulama kayıtları etkilenmez.").setPositiveButton("Sil",(d,w)->deleteSession(id)).setNegativeButton("Vazgeç",null).show();
    }
    void deleteSession(String id){
        if(busy)return;start("Yerel inceleme siliniyor…");ui.removeCallbacks(checkpointTask);
        work.execute(()->{try{
            removeTree(EvidenceCase.caseDirectory(this,id));if(!getPreferences(MODE_PRIVATE).edit().remove("resume_case").commit())throw new IOException("Oturum başvurusu temizlenemedi.");
            evidence=null;meta=null;rawOwner=null;rawBitmap=null;rawFrame=-1;preparedOwner=null;temporalOwner=null;Arrays.fill(preparedFiles,null);Arrays.fill(preparedKeys,"");Arrays.fill(preparedDetails,null);
            postUi(()->{loaded=false;frames=current=0;viewer.setImages(null,null,true);position.setText("Kare: —");comparisonInfo.setVisibility(View.GONE);timeline.setMax(0);crop=null;perspective=null;trackAnchor=-1;masks.clear();maskPresentation=false;updateMaskControls();finish("Yerel inceleme silindi");});
        }catch(Exception ex){postUi(()->{loaded=false;evidence=null;viewer.setImages(null,null,true);fail(ex);});}});
    }
    void buildFastIndex(){
        if(!loaded||busy)return;final EvidenceCase e=evidence;final FfEngine.Meta m=meta;final int total=frames;
        new AlertDialog.Builder(this).setTitle("Doğrulanmış hızlı kare dizini").setMessage("Video bir kez baştan sona çözülür. Her kaynak karenin RGB piksel SHA-256 değeri saklanır. Sonraki uzak kare erişimleri bu değerlerle doğrulanır. Uzun videolarda hazırlık zaman alabilir; kaynak değişmez.").setPositiveButton("Hazırla",(d,w)->{
            start("Hızlı kare dizini hazırlanıyor…");
            work.execute(()->{File hashes=new File(e.dir,FfEngine.FAST_HASH_FILE);try{
                e.verifyOriginal(engine,(f,l)->report(.1*f,l));engine.buildFrameHashes(e.source,m,total,hashes,e.diagnostic,(f,l)->report(.1+.8*f,l));
                JSONObject hash=EvidenceCase.digest(hashes,engine,null);e.append("FAST_INDEX_CREATED",new JSONObject().put("frames",total).put("algorithm","decoded_rgb24_sha256").put("digest",hash));
                postUi(()->{finish("Hızlı kare dizini hazır");requestPreview(false,false);});
            }catch(Exception|OutOfMemoryError ex){hashes.delete();postUi(()->{if(engine.cancelled){finish("Hızlı dizin iptal edildi");requestPreview(false,false);}else fail(ex instanceof Exception?(Exception)ex:new IOException("Hızlı dizin için bellek yetersiz."));});}});
        }).setNegativeButton("Vazgeç",null).show();
    }
    static String fmt(double n){return Double.isFinite(n)?String.format(Locale.US,"%.3f",n):"—";}
    void updateFrameText(){if(!loaded)return;if(trackAnchor>=0&&trackAnchor!=current){trackAnchor=-1;updateMaskControls();Toast.makeText(this,"Kare değişti: Takip için bu karede yeni hedef seçin.",Toast.LENGTH_SHORT).show();}try{FfEngine.At at=FfEngine.frameAt(evidence.indexBin,current);position.setText("Kare "+(current+1)+"/"+frames+"  •  "+fmt(at.pts)+" sn"+(at.key?"  •  Keyframe":""));}catch(Exception e){position.setText("Kare "+(current+1)+"/"+frames);}}
    void move(int delta){if(!loaded||busy)return;current=Math.max(0,Math.min(frames-1,current+delta));timeline.setProgress(current);updateFrameText();requestPreview(false,false);}
    void seekExact(){EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setHint("1 – "+frames);new AlertDialog.Builder(this).setTitle("Kare numarası").setView(input).setPositiveButton("Git",(d,w)->{try{int n=Integer.parseInt(input.getText().toString());if(n>=1&&n<=frames){current=n-1;timeline.setProgress(current);updateFrameText();requestPreview(false,false);}}catch(Exception ignored){}}).setNeutralButton(new File(evidence.dir,FfEngine.FAST_HASH_FILE).isFile()?"Dizini yenile":"Hızlı dizin",(d,w)->buildFastIndex()).setNegativeButton("Vazgeç",null).show();}
    void select(boolean mask){
        plateManualPending=false;
        if(!loaded||busy)return;cancelFilterRestart();viewer.cancelPerspective();stopPlayback();if(shownFrame!=current||viewer.original==null){Toast.makeText(this,"Kare hazırlanıyor.",Toast.LENGTH_SHORT).show();return;}
        if(crop!=null||rotation!=0){new AlertDialog.Builder(this).setMessage("Alan seçimi tam, döndürülmemiş kare üzerinde yapılır. Önce kırpmayı kaldırın ve döndürmeyi 0° konumuna getirin.").setPositiveButton("Tamam",null).show();return;}
        selectMask=mask;setViewMode(0);viewer.selecting=true;region.setText(mask?"Yalnızca sunum kopyasında gizlenecek bölgeyi sürükleyin.":"Kırpılacak bölgeyi görüntü üzerinde sürükleyin.");
    }
    static Bitmap bitmap(File f)throws IOException{Bitmap b=BitmapFactory.decodeFile(f.getAbsolutePath());if(b==null)throw new IOException("PNG çözümü başarısız.");return b;}
    static Bitmap reference(Bitmap source,Recipe r){
        Bitmap b=source;if(r.crop!=null&&b.getWidth()>=2&&b.getHeight()>=2){RectF q=r.crop;int w=b.getWidth(),h=b.getHeight();int x=Math.max(0,Math.min(w-2,Recipe.evenFloor(q.left,w))),y=Math.max(0,Math.min(h-2,Recipe.evenFloor(q.top,h)));int cw=Math.min(w-x,Math.max(2,Recipe.evenFloor(q.width(),w))),ch=Math.min(h-y,Math.max(2,Recipe.evenFloor(q.height(),h)));b=Bitmap.createBitmap(b,x,y,cw,ch);}
        if(r.rotation!=0){Matrix m=new Matrix();m.postRotate(r.rotation);b=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);}return b;
    }
    void ensureRaw(Input in,FfEngine e)throws Exception{
        if(rawOwner==in.ec&&rawFrame==in.frame&&rawBitmap!=null&&rawPng.isFile())return;
        rawOwner=null;rawFrame=-1;deintFrame=-1;rawBitmap=null;
        rawPng=previewCache.get(e,in.ec.source,in.md,in.frame,in.total,in.ec.dir,in.ec.diagnostic);
        rawBitmap=bitmap(rawPng);rawFrame=in.frame;rawOwner=in.ec;
        if(previewCache.verifiedNewWindow)in.ec.append("FAST_FRAME_WINDOW_VERIFIED",new JSONObject().put("first_frame_zero_based",previewCache.verifiedFirst).put("last_frame_zero_based",previewCache.verifiedLast).put("algorithm","decoded_rgb24_sha256"));
    }
    Recipe resolve(Input in,FfEngine e)throws Exception{
        ensureRaw(in,e);AutoTune.Stats st=(in.flags&(AutoTune.AUTO|AutoTune.DETAIL|AutoTune.PLATE|AutoTune.PERSON|AutoTune.VEHICLE|AutoTune.TEXT|AutoTune.HORIZONTAL|AutoTune.VERTICAL))!=0?AutoTune.analyze(rawBitmap,in.crop):AutoTune.NEUTRAL;
        AutoTune.Values v=AutoTune.combine(st,in.flags,in.b,in.c,in.g,in.s,in.n);
        int resolved=AutoTune.resolveProfiles(st,in.flags);
        int sw=rawBitmap.getWidth(),sh=rawBitmap.getHeight();
        if((resolved&TemporalFusion.FLAG)!=0&&DetailMode.textual(resolved)){
            if(SuperResolution.supported(sw,sh))resolved|=SuperResolution.FLAG;
            else if(in.crop!=null&&in.masks.isEmpty()){
                int l=Math.max(0,Math.min(sw-2,Recipe.evenFloor(in.crop.left,sw))),t=Math.max(0,Math.min(sh-2,Recipe.evenFloor(in.crop.top,sh)));
                int rw=Math.max(2,Math.min((sw-l)&~1,Recipe.evenFloor(in.crop.width(),sw))),rh=Math.max(2,Math.min((sh-t)&~1,Recipe.evenFloor(in.crop.height(),sh)));
                if(SuperResolution.localPatch(sw,sh,new TemporalFusion.Area(l,t,l+rw,t+rh))!=null)resolved|=SuperResolution.FLAG|SuperResolution.LOCAL;
            }
        }
        Recipe result=new Recipe(v.b,v.c,v.g,v.s,v.n,v.gray,v.norm,v.deint||(((in.flags&(AutoTune.AUTO|TemporalFusion.FLAG))!=0)&&in.md.interlaced),in.rot,in.crop,in.masks,0,Math.max(0,in.total-1),false,in.speed,resolved).withTiming(in.speed,in.frameRate).withPerspective(in.perspective).withComputeMode(in.computeMode);
        if((in.flags&TargetTrack.FLAG)!=0&&in.crop!=null)result=result.withTracking(in.frame);
        return result.superEnabled()||result.trackingEnabled()?result.alignCrop(rawBitmap.getWidth(),rawBitmap.getHeight()):result;
    }
    static double pixelDifference(Bitmap a,Bitmap b){
        int w=a.getWidth(),h=a.getHeight();
        if(w!=b.getWidth()||h!=b.getHeight())return -1;
        int step=Math.max(1,(int)Math.ceil(Math.sqrt(w*(double)h/10000)));
        long total=0,count=0;
        for(int y=0;y<h;y+=step)for(int x=0;x<w;x+=step){
            total+=Math.abs(FrameFilters.lum(a.getPixel(x,y))-FrameFilters.lum(b.getPixel(x,y)));count++;
        }
        return count==0?-1:(double)total/count;
    }
    Preview produce(Input in)throws Exception{
        Recipe r=resolve(in,previewEngine);File base=rawPng;
        if(r.deinterlace&&!r.rawPipeline()){
            deintPng=new File(in.ec.dir,"live-deinterlace.png");
            if(deintFrame!=in.frame||!deintPng.isFile()){deintPng.delete();previewEngine.extract(in.ec.source,in.md,in.frame,"bwdif=mode=send_frame:parity=auto:deint=interlaced",deintPng,in.ec.diagnostic);deintFrame=in.frame;}
            base=deintPng;
        }
        Preview x=new Preview();x.full=rawBitmap;x.ref=reference(rawBitmap,r);x.recipe=r;
        String graph=r.processingStream().graph(in.presentation,false,false);File result=new File(in.ec.dir,"live-processed.png");
        if(r.rawPipeline()){
            int w=rawBitmap.getWidth(),h=rawBitmap.getHeight();String key=in.frame+"|window="+r.temporalWindow()+"|adaptive="+((r.profiles&TemporalFusion.ADAPTIVE)!=0)+"|deint="+r.deinterlace+"|compute="+r.computeMode+"|sr="+r.superEnabled()+"|"+((r.superEnabled()||r.restorationEnabled())?r.sharpness+"|"+r.noise+"|"+r.profiles:"")+"|"+(r.crop==null?"full":Recipe.rectJson(r.crop).toString());
            if(temporalOwner!=in.ec||!key.equals(temporalKey)||temporalRaw==null||!temporalRaw.isFile()){
                temporalOwner=null;temporalKey="";temporalRaw=new File(in.ec.dir,"live-temporal.yuv");
                temporalSummary=previewEngine.temporalFrame(in.ec.source,in.md,r,in.frame,in.total,w,h,temporalRaw,in.ec.diagnostic);
                temporalOwner=in.ec;temporalKey=key;
                int radius=previewEngine.effectiveRadiusForSource(r,w,h);
                in.ec.append("TEMPORAL_FRAME_RECONSTRUCTED",new JSONObject().put("center_frame_zero_based",in.frame).put("first_candidate",Math.max(0,in.frame-radius)).put("last_candidate",Math.min(in.total-1,in.frame+radius)).put("requested_window",r.temporalWindow()).put("effective_window",2*radius+1).put("result",temporalSummary).put("recipe",r.json()));
            }
            TemporalFusion.Area previewArea=FfEngine.temporalArea(r,w,h);
            int pw=r.localSuperEnabled()?previewArea.r-previewArea.l:w,ph=r.localSuperEnabled()?previewArea.b-previewArea.t:h;
            previewEngine.temporalPreview(temporalRaw,pw*r.sampleScale(),ph*r.sampleScale(),graph,result,in.ec.diagnostic);x.processed=bitmap(result);x.temporalSummary=temporalSummary;
        }else{
            
            if("null".equals(graph)&&!r.deinterlace)x.processed=rawBitmap;
            else{previewEngine.preview(base,graph,result,in.ec.diagnostic);x.processed=bitmap(result);}
        }
        Bitmap matched=x.processed;
        if(matched.getWidth()!=x.ref.getWidth()||matched.getHeight()!=x.ref.getHeight())matched=Bitmap.createScaledBitmap(matched,x.ref.getWidth(),x.ref.getHeight(),true);
        if(in.perspective==null&&!in.presentation){
            x.pixelDiff=pixelDifference(x.ref,matched);
            int w=x.ref.getWidth(),h=x.ref.getHeight();
            SourceAnalysis.Quality qa=SourceAnalysis.measure(luma(x.ref),w,h,0,0,w,h),qb=SourceAnalysis.measure(luma(matched),w,h,0,0,w,h);
            x.quality=String.format(Locale.US,"Kenar enerjisi %.0f→%.0f • Uç ton %.1f→%.1f%%",qa.edge,qb.edge,qa.clipped,qb.clipped).replace('.',',');
        }else x.quality="Geometri/maske değişti; piksel kalite karşılaştırması yok.";
        if(matched!=x.processed)matched.recycle();
        if((in.flags&AutoTune.PLATE)!=0&&in.crop!=null&&x.ref.getWidth()*((long)x.ref.getHeight())<=120000){
            FrameRanking.Quality q=FrameRanking.measure(luma(x.ref),x.ref.getWidth(),x.ref.getHeight(),0,0,x.ref.getWidth(),x.ref.getHeight());
            if(q!=null)x.plateQuality=String.format(Locale.US,"\nKaynak ayrıntı puanı %.1f/100 • %s",q.score,PlateSearch.limit(x.ref.getHeight(),q.score));
        }
        return x;
    }
    void requestPreview(boolean reset,boolean reveal){
        cancelTimingRestart();viewer.cancelPerspective();
        int resume=reveal&&!reset?(videoVisible?playback.getCurrentPosition():filterResumeMs):-1;
        cancelFilterRestart();stopPlayback();if(resume<0&&playRequested&&!videoVisible)updatePlayColor(false);revision++;
        if(resume>=0&&loaded&&!busy){if(viewer.mode==0)setViewMode(1);filterResumeMs=resume;updatePlayColor(true);progressLabel.setText("Filtreli oynatma güncelleniyor…");ui.postDelayed(filterRestart,500);return;}resetPreviewZoom|=reset;if(reveal&&viewer.mode==0&&!viewer.selecting)setViewMode(1);
        if(!loaded||busy)return;scheduleCheckpoint();ui.removeCallbacks(previewTask);ui.postDelayed(previewTask,70);
    }
    void runPreview(){
        if(!loaded||busy||videoVisible||previewRunning||destroyed)return;
        final long token=revision;final Input in=snapshot();final boolean reset=resetPreviewZoom;resetPreviewZoom=false;previewRunning=true;previewEngine.begin();comparisonInfo.setText("Kaynak kare işleniyor…");comparisonInfo.setVisibility(View.VISIBLE);progressLabel.setText(Restoration.mode(in.flags)!=0?"Bulanıklık gideriliyor…":(in.flags&TemporalFusion.FLAG)!=0?"Komşu kareler hizalanıyor…":"Canlı kare hazırlanıyor…");progress.setIndeterminate(true);
        work.execute(()->{try{
            Preview x=produce(in);
            postUi(()->{previewRunning=false;if(!busy&&!videoVisible&&loaded&&evidence==in.ec&&current==in.frame&&token==revision){
                shownFrame=in.frame;
                String size=x.ref.getWidth()+"×"+x.ref.getHeight()+" px";
                String sourceNotice=(in.flags&AutoTune.PLATE)!=0?(in.crop==null?"\nPlaka çözümle ile hedef bölgesini seçin.": "\n"+(x.ref.getHeight()<24?"Küçük kaynak plaka alanı; karakterler doğrulanamayabilir.":"Karakter doğrulaması yapılmadı.")+" Büyütme yeni harf bilgisi değildir."):"";
                String count=!x.recipe.temporalRequested()||x.temporalSummary.isEmpty()?"Tek kare":x.temporalSummary.split(" ")[0]+" kaynak kare";
                int srStatus=x.temporalSummary.indexOf("2×: ");if(srStatus<0)srStatus=x.temporalSummary.indexOf("Kurtarma: ");
                comparisonInfo.setText(size+(x.recipe.superEnabled()?" → "+x.processed.getWidth()+"×"+x.processed.getHeight()+" örnekleme":"")+" • "+count+(x.pixelDiff>=0?" • Piksel farkı "+String.format(Locale.US,"%.1f",x.pixelDiff).replace('.',',')+"/255":"")+(srStatus>=0?"\n"+x.temporalSummary.substring(srStatus):x.ref.getWidth()<64||x.ref.getHeight()<20?"\nKüçük kaynak alanı; karakterler doğrulanamayabilir.":"")+sourceNotice+x.plateQuality);
                comparisonInfo.setVisibility(View.VISIBLE);viewer.presentation=in.presentation;viewer.temporal=x.recipe.temporalRequested();viewer.superSample=x.recipe.superEnabled();viewer.setImages(x.ref,x.processed,reset);state.setText("Orijinal "+x.full.getWidth()+"×"+x.full.getHeight()+" • İşlenmiş "+x.processed.getWidth()+"×"+x.processed.getHeight());
                Recipe r=x.recipe;effective.setText((x.temporalSummary.isEmpty()?"":x.temporalSummary+"\n")+"Kaynak alan "+x.ref.getWidth()+"×"+x.ref.getHeight()+" px • "+(r.superEnabled()?"2× alt piksel çözümleme • ":"")+(r.restorationEnabled()?"İstenen: "+Restoration.label(r.profiles)+" • "+DetailMode.directionLabel(r.profiles)+" • "+DetailMode.blurSize(r.profiles)+" px • ":!r.superEnabled()&&DetailMode.active(r.profiles)?DetailMode.directionLabel(r.profiles)+" ters filtre • "+DetailMode.blurSize(r.profiles)+" px • ":"")+"Etkin: Parlaklık "+r.brightness+" • Kontrast "+r.contrast+" • Gama "+r.gamma+" • Netlik "+r.sharpness+" • Gürültü "+r.noise+(r.speed<1?" • "+PlaybackTiming.speedLabel(r.speed):"")+"\n"+x.quality);
                progressLabel.setText(token==revision?"Kare hazır":"Canlı filtre uygulanıyor…");progress.setIndeterminate(token!=revision);if(token==revision)progress.setProgress(100);
            }
            if(!busy&&!videoVisible&&loaded&&token!=revision){ui.removeCallbacks(previewTask);ui.post(previewTask);}
            });
        }catch(Exception|OutOfMemoryError ex){postUi(()->{
            previewRunning=false;if(!busy&&!videoVisible&&loaded&&evidence==in.ec&&token==revision){progress.setIndeterminate(false);progress.setProgress(0);progressLabel.setText("Kare işlenemedi");state.setText(ex.getMessage()==null?"Kare için bellek yetersiz.":ex.getMessage());}
            if(!busy&&!videoVisible&&loaded&&token!=revision){ui.removeCallbacks(previewTask);ui.post(previewTask);}
        });}});
    }
    static byte[] luma(Bitmap b){
        int w=b.getWidth(),h=b.getHeight();byte[] result=new byte[w*h];int[] row=new int[w];
        for(int y=0;y<h;y++){b.getPixels(row,0,w,0,y,w,1);for(int x=0;x<w;x++)result[y*w+x]=(byte)FrameFilters.lum(row[x]);}
        return result;
    }
    boolean plateManualPending=false;
    void selectPlateManually(){select(false);plateManualPending=viewer.selecting;}
    void findPlateCandidate(){
        if(!loaded||busy)return;
        if(maskPresentation||perspective!=null){Toast.makeText(this,"Otomatik plaka çözümleme için sunum maskesini ve sabit perspektifi kapatın.",Toast.LENGTH_LONG).show();requestPreview(false,false);return;}
        if(crop!=null){
            new AlertDialog.Builder(this).setTitle("Plaka hedefi")
                .setItems(new String[]{"Seçili alanı plaka olarak kullan","Seçili alanda plaka ara","Tam kaynak karede plaka ara"},(d,i)->{if(i==0)beginPlateRanking();else scanPlate(i==1);})
                .setNegativeButton("Vazgeç",(d,i)->requestPreview(false,false)).show();
        }else scanPlate(false);
    }
    void scanPlate(boolean selected){
        if(!loaded||busy)return;final Input in=snapshot();start("Kaynak çözünürlükte plaka adayları aranıyor…");
        work.execute(()->{try{
            ensureRaw(in,engine);Bitmap raw=rawBitmap;int w=raw.getWidth(),h=raw.getHeight();
            int l=0,t=0,r=w,b=h;
            if(selected&&in.crop!=null){l=Math.max(0,Math.round(in.crop.left*w));t=Math.max(0,Math.round(in.crop.top*h));r=Math.min(w,Math.round(in.crop.right*w));b=Math.min(h,Math.round(in.crop.bottom*h));}
            List<PlateSearch.Hit> hits=PlateSearch.find(luma(raw),w,h,l,t,r,b,selected,f->{engine.check();report(f,"Kaynak çözünürlükte plaka adayları aranıyor");});
            JSONArray audit=new JSONArray();for(PlateSearch.Hit hit:hits)audit.put(new JSONObject().put("x",hit.l).put("y",hit.t).put("width",hit.width()).put("height",hit.height()).put("geometry_score",hit.score));
            in.ec.append("PLATE_REGION_PROPOSALS",new JSONObject().put("frame_zero_based",in.frame).put("algorithm",PlateSearch.MODEL).put("candidates",audit).put("recognition",false));
            if(hits.isEmpty()){postUi(()->{finish("Plaka adayı bulunamadı");new AlertDialog.Builder(this).setTitle("Plaka alanı bulunamadı").setMessage("Kaynakta güvenli bir aday seçilemedi. Plakayı elle işaretleyin; ardından ayrıntılı kare taraması başlatılacaktır.").setPositiveButton("Alan seç",(d,i)->selectPlateManually()).setNegativeButton("Vazgeç",(d,i)->requestPreview(false,false)).show();});return;}
            List<Bitmap> thumbs=new ArrayList<>();for(PlateSearch.Hit hit:hits){Bitmap sub=Bitmap.createBitmap(raw,hit.l,hit.t,hit.width(),hit.height());float f=Math.min(1f,480f/Math.max(sub.getWidth(),sub.getHeight()));Bitmap thumb=f==1?sub:Bitmap.createScaledBitmap(sub,Math.max(1,Math.round(sub.getWidth()*f)),Math.max(1,Math.round(sub.getHeight()*f)),true);if(thumb!=sub&&sub!=raw)sub.recycle();thumbs.add(thumb);}
            postUi(()->{finish("Olası plaka alanları bulundu");showPlateHit(in,hits,thumbs,w,h,0);});
        }catch(Exception|OutOfMemoryError e){postUi(()->fail(e instanceof Exception?(Exception)e:new IOException("Plaka arama bellek sınırı.")));}});
    }
    void showPlateHit(Input in,List<PlateSearch.Hit> hits,List<Bitmap> thumbs,int w,int h,int index){
        if(!loaded||busy||in.ec!=evidence||current!=in.frame)return;
        PlateSearch.Hit hit=hits.get(index);ImageView image=new ImageView(this);image.setImageBitmap(thumbs.get(index));image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setAdjustViewBounds(true);image.setMaxHeight(dp(240));
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Olası plaka "+(index+1)+"/"+hits.size()+" • "+hit.width()+"×"+hit.height()+" px")
            .setMessage("Bu yalnız kaynak görüntüden bulunan geometrik adaydır. Doğru plaka ise onaylayın. En net komşu kare otomatik seçilecek.").setView(image)
            .setPositiveButton("Plakayı çözümle",(d,i)->{crop=new RectF(hit.l/(float)w,hit.t/(float)h,hit.r/(float)w,hit.b/(float)h);rotation=0;trackAnchor=-1;perspective=null;updateMaskControls();beginPlateRanking();})
            .setNegativeButton("Elle seç",(d,i)->{requestPreview(false,false);selectPlateManually();})
            .setOnCancelListener(d->requestPreview(false,false));
        if(hits.size()>1)dialog.setNeutralButton("Sonraki aday",(d,i)->showPlateHit(in,hits,thumbs,w,h,(index+1)%hits.size()));
        dialog.show();
    }
    void beginPlateRanking(){
        if(!loaded||busy||crop==null)return;
        profiles|=AutoTune.PLATE|AutoTune.DETAIL|TemporalFusion.FLAG|TemporalFusion.ADAPTIVE|Restoration.AUTO;
        profiles&=~(TemporalFusion.WINDOW9|TemporalFusion.WINDOW15);
        if(!meta.interlaced)profiles&=~AutoTune.DEINTERLACE;
        trackAnchor=-1;updateProfiles();updateMaskControls();searchSharp(0,true);
    }
    void beginPerspective(){
        if(!loaded||busy)return;cancelFilterRestart();stopPlayback();
        if(trackAnchor>=0){new AlertDialog.Builder(this).setTitle("Sabit perspektif").setMessage("Köşe düzeltmesi bu kare için geçerlidir. Değişen araç açısında sabit perspektif yanıltıcı olabilir. Köşe önermek için hedef takibini kapatın.").setPositiveButton("Takibi kapat",(d,i)->{trackAnchor=-1;updateMaskControls();beginPerspective();}).setNegativeButton("Vazgeç",null).show();return;}
        if(crop==null||rotation!=0){Toast.makeText(this,"Önce plaka alanını seçin; döndürme 0° olmalı.",Toast.LENGTH_LONG).show();return;}
        if(shownFrame!=current||viewer.original==null){Toast.makeText(this,"Kaynak kare hazırlanıyor.",Toast.LENGTH_SHORT).show();return;}
        Bitmap source=viewer.original;
        final float[] proposed=(long)source.getWidth()*source.getHeight()<=120_000?PlateSearch.cornerProposal(luma(source),source.getWidth(),source.getHeight()):null;
        if(proposed!=null&&perspective==null){
            Bitmap marked=source.copy(Bitmap.Config.ARGB_8888,true);Canvas canvas=new Canvas(marked);Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);pen.setColor(0xff22c55e);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(Math.max(1,source.getWidth()/100f));
            Path outline=new Path();for(int i=0;i<4;i++){float x=proposed[i*2]*marked.getWidth(),y=proposed[i*2+1]*marked.getHeight();if(i==0)outline.moveTo(x,y);else outline.lineTo(x,y);}outline.close();canvas.drawPath(outline,pen);
            ImageView image=new ImageView(this);image.setImageBitmap(marked);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setMaxHeight(dp(220));
            new AlertDialog.Builder(this).setTitle("Kaynak kenarlarından köşe önerisi").setMessage("Yeşil çizgiyi kaynağa göre kontrol edin. Bu sabit dönüşüm, plaka açısı değişen karelerde yeniden doğrulanmalıdır.").setView(image)
                .setPositiveButton("Köşeleri uygula",(d,i)->{perspective=new Perspective(proposed);updateMaskControls();requestPreview(true,true);})
                .setNeutralButton("Elle seç",(d,i)->{setViewMode(0);viewer.resetZoom();viewer.beginPerspective();})
                .setNegativeButton("Vazgeç",null).show();return;
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Perspektif düzeltme")
                .setMessage("Orijinal kırpılmış alanda sırayla sol üst, sağ üst, sağ alt, sol alt köşeye dokunun. Sabit dönüşüm tüm karelere uygulanır; hareket eden plaka için önce uygun kareyi bulun.")
                .setPositiveButton("Köşeleri seç",(d,w)->{setViewMode(0);viewer.resetZoom();viewer.beginPerspective();})
                .setNegativeButton("Vazgeç",null);
        if(perspective!=null)dialog.setNeutralButton("Düzeltmeyi kaldır",(d,w)->{perspective=null;updateMaskControls();requestPreview(true,true);});
        dialog.show();
    }
    static final class SearchTarget {
        final int w,h,rw,rh,initialX,initialY;final byte[] initial;byte[] prev;
        int x,y;
        SearchTarget(byte[] data,int w,int h,RectF roi){
            this.w=w;this.h=h;initial=prev=data;
            x=initialX=Math.max(0,Math.min(w-1,Math.round(roi.left*w)));
            y=initialY=Math.max(0,Math.min(h-1,Math.round(roi.top*h)));
            rw=Math.max(1,Math.min(w-x,Math.round(roi.width()*w)));rh=Math.max(1,Math.min(h-y,Math.round(roi.height()*h)));
        }
        boolean advance(byte[] data){
            int pad=Math.max(4,Math.min(24,Math.max(rw,rh)/4));
            TemporalFusion.Match m=TemporalFusion.match(prev,data,w,h,Math.max(0,x-pad),Math.max(0,y-pad),Math.min(w,x+rw+pad),Math.min(h,y+rh+pad),1);
            if(m==null)return false;int nx=x+(int)Math.round(m.x),ny=y+(int)Math.round(m.y);
            if(nx<0||ny<0||nx+rw>w||ny+rh>h)return false;
            // Reject drift to another patch even if a chain of locally acceptable matches exists.
            double check=TemporalFusion.score(initial,data,w,h,initialX,initialY,initialX+rw,initialY+rh,Math.max(1,Math.max(rw,rh)/30),nx-initialX,ny-initialY);
            if(!Double.isFinite(check)||check>25)return false;
            x=nx;y=ny;prev=data;return true;
        }
        RectF region(){return new RectF(x/(float)w,y/(float)h,(x+rw)/(float)w,(y+rh)/(float)h);}
        void rank(FrameRanking ranking,int frame,byte[] data){ranking.offer(frame,data,w,h,x,y,x+rw,y+rh);}
    }
    void findSharp(){
        if(!loaded||busy)return;
        String[] options=crop==null?new String[]{"Yakın ±15 kare","Yakın ±150 kare","Tüm video"}:new String[]{"Yakın ±15 kare","İleri 150 kare (hedef takibi)","Videonun kalanı (hedef takibi)"};
        new AlertDialog.Builder(this).setTitle("Kaynak kare arama kapsamı").setItems(options,(d,i)->searchSharp(i)).setNegativeButton("Vazgeç",null).show();
    }
    void searchSharp(int scope){searchSharp(scope,false);}
    void searchSharp(int scope,boolean plateAuto){
        if(!loaded||busy)return;final Input in=snapshot();start("Kaynak çözünürlükte kareler taranıyor…");
        work.execute(()->{try{
            ensureRaw(in,engine);int w=rawBitmap.getWidth(),h=rawBitmap.getHeight(),size=TemporalFusion.size(w,h);
            if((long)size*5>Runtime.getRuntime().maxMemory()*.65)throw new IOException("Kaynak çözünürlük için cihaz belleği yetersiz.");
            int range=plateAuto?45:15;
            int lo=scope==0?Math.max(0,in.frame-range):in.crop!=null?in.frame:scope==1?Math.max(0,in.frame-150):0;
            int hi=scope==0?Math.min(in.total-1,in.frame+range):scope==1?Math.min(in.total-1,in.frame+150):in.total-1;
            final int[] used={0};final FrameRanking ranking=new FrameRanking(in.frame);
            if(in.crop==null){
                engine.scanRaw(in.ec.source,in.md,lo,hi,w,h,(i,bytes)->{
                    ranking.offer(i,bytes,w,h,0,0,w,h);used[0]++;return true;
                },in.ec.diagnostic,this::report);
            }else{
                final SearchTarget[] forward={null};final byte[][] initial={null};
                engine.scanRaw(in.ec.source,in.md,in.frame,hi,w,h,(i,bytes)->{
                    if(forward[0]==null){initial[0]=bytes;forward[0]=new SearchTarget(bytes,w,h,in.crop);}
                    else if(!forward[0].advance(bytes))return false;
                    used[0]++;forward[0].rank(ranking,i,bytes);
                    return true;
                },in.ec.diagnostic,(f,l)->report(scope==0?.55*f:f,l));
                // Backward search for the short scope in bounded chunks at native scale.
                // No full decoded frame sequence is written to storage.
                if(lo<in.frame&&initial[0]!=null){
                    SearchTarget trace=new SearchTarget(initial[0],w,h,in.crop);
                    int chunk=Math.max(1,Math.min(8,(int)(Runtime.getRuntime().maxMemory()*.12/size)));boolean good=true;
                    for(int end=in.frame-1;end>=lo&&good;){
                        int begin=Math.max(lo,end-chunk+1);List<byte[]> buf=new ArrayList<>();
                        engine.scanRaw(in.ec.source,in.md,begin,end,w,h,(i,bytes)->{buf.add(bytes);return true;},in.ec.diagnostic,(f,l)->{});
                        for(int k=buf.size()-1;k>=0;k--){
                            engine.check();byte[] bytes=buf.get(k);if(!trace.advance(bytes)){good=false;break;}
                            used[0]++;trace.rank(ranking,begin+k,bytes);
                        }
                        buf.clear();end=begin-1;report(.55+.45*(in.frame-end-1)/(in.frame-lo),"Önceki hedef kareleri inceleniyor");
                    }
                }
            }
            engine.check();
            int count=used[0];List<FrameRanking.Candidate> candidates=ranking.top();JSONArray records=new JSONArray();
            for(FrameRanking.Candidate c:candidates)records.put(candidateJson(c,w,h,in.crop!=null));
            in.ec.append("SHARP_FRAME_CANDIDATES",new JSONObject().put("method",FrameRanking.METHOD).put("first_requested",lo).put("last_requested",hi).put("starting_frame",in.frame).put("matched_frames",count).put("native_width",w).put("native_height",h).put("candidates",records).put("recognition",false));
            if(plateAuto&&!candidates.isEmpty()){
                FrameRanking.Candidate best=candidates.get(0);
                in.ec.append("PLATE_BEST_SOURCE_FRAME",candidateJson(best,w,h,true).put("source_frames_matched",count).put("first_requested",lo).put("last_requested",hi).put("rank_method",FrameRanking.METHOD).put("recognition",false));
                final boolean canTrack=in.masks.isEmpty()&&in.perspective==null&&best.r-best.l>=8&&best.b-best.t>=8&&(long)w*h*best.frame<=512L*1024*1024&&(long)w*h*best.frame<in.ec.dir.getUsableSpace()/2;
                postUi(()->{current=best.frame;crop=candidateCrop(best,w,h);perspective=null;rotation=0;trackAnchor=canTrack?current:-1;timeline.setProgress(current);updateFrameText();updateMaskControls();updateProfiles();finish("En iyi kaynak kare seçildi • "+count+"/"+(hi-lo+1));setViewMode(2);requestPreview(true,false);Toast.makeText(this,PlateSearch.limit(best.b-best.t,best.q.score)+(canTrack?"":" Takip için cihaz alanı veya geometri sınırlı."),Toast.LENGTH_LONG).show();});
            }else postUi(()->showFrameCandidates(in,candidates,count,hi-lo+1,w,h));
        }catch(Exception|OutOfMemoryError e){postUi(()->fail(e instanceof Exception?(Exception)e:new IOException("Kare arama bellek sınırı.")));}});
    }
    static RectF candidateCrop(FrameRanking.Candidate c,int w,int h){
        return new RectF(c.l/(float)w,c.t/(float)h,c.r/(float)w,c.b/(float)h);
    }
    static JSONObject candidateJson(FrameRanking.Candidate c,int w,int h,boolean roi)throws JSONException{
        return new JSONObject().put("frame_zero_based",c.frame).put("source_score",c.q.score)
                .put("contrast_p90_p10",c.q.contrast).put("noise_indicator",c.q.noise)
                .put("clipped_percent",c.q.clipped).put("edge_coherence_percent",c.q.coherence)
                .put("samples",c.q.samples).put("source_area_width",c.r-c.l).put("source_area_height",c.b-c.t)
                .put("tracked_crop",roi?Recipe.rectJson(candidateCrop(c,w,h)):JSONObject.NULL);
    }
    void showFrameCandidates(Input in,List<FrameRanking.Candidate> candidates,int count,int requested,int w,int h){
        String status=count+" / "+requested+" kaynak kare"+(in.crop!=null&&count<requested?" • Hedef eşleşmesi sınırlı":"");
        finish(status);
        if(candidates.isEmpty()){
            new AlertDialog.Builder(this).setTitle("Kare adayı yok").setMessage("İncelenebilir bir kaynak alanı bulunamadı. Daha geniş bir alan seçip tekrar deneyin.").setPositiveButton("Tamam",null).show();
            requestPreview(false,false);return;
        }
        String[] items=new String[candidates.size()];
        for(int i=0;i<items.length;i++){
            FrameRanking.Candidate c=candidates.get(i);
            String timestamp="";try{timestamp=" • "+fmt(FfEngine.frameAt(in.ec.indexBin,c.frame).pts)+" sn";}catch(IOException ignored){}
            items[i]=String.format(Locale.forLanguageTag("tr-TR"),"Kare %d%s • %.1f/100 ayrıntı puanı\n%d×%d px • Kenar tutarlılığı %.0f%%\nKontrast %.0f • Gürültü %.1f • Doygun uç %.1f%%",c.frame+1,timestamp,c.q.score,c.r-c.l,c.b-c.t,c.q.coherence,c.q.contrast,c.q.noise,c.q.clipped);
        }
        new AlertDialog.Builder(this).setTitle("Kaynak kare adayları\n"+status+"\nPuan, plaka doğrulaması değildir.")
                .setItems(items,(d,i)->selectFrameCandidate(in,candidates.get(i),w,h,count))
                .setNegativeButton("Vazgeç",(d,i)->requestPreview(false,false))
                .setOnCancelListener(d->requestPreview(false,false)).show();
    }
    void selectFrameCandidate(Input in,FrameRanking.Candidate selected,int w,int h,int count){
        if(!loaded||busy||evidence!=in.ec)return;
        final RectF tracked=in.crop==null?null:candidateCrop(selected,w,h);
        start("Kare adayı hazırlanıyor…");
        work.execute(()->{try{
            in.ec.append("SHARP_FRAME_SELECTED",candidateJson(selected,w,h,in.crop!=null).put("method",FrameRanking.METHOD).put("starting_frame",in.frame).put("matched_frames",count));
            postUi(()->{current=selected.frame;crop=tracked;trackAnchor=-1;if(current!=in.frame)perspective=null;timeline.setProgress(current);updateFrameText();updateMaskControls();finish("Kaynak kare seçildi");setViewMode(2);requestPreview(false,false);});
        }catch(Exception e){postUi(()->fail(e));}});
    }
    void updatePlayColor(boolean active){playRequested=active;refreshPlayAppearance();}
    void refreshPlayAppearance(){
        if(play==null)return;
        play.setSelected(playRequested);play.setBackgroundTintList(null);play.setTextColor(playRequested?Color.WHITE:0xff14532d);
        play.setBackground(bg(playRequested?0xff15803d:0xff86efac,playRequested?0xff14532d:0xff4ade80,8));
        play.setAlpha(playRequested||loaded&&!busy?1f:.45f);play.setEnabled(loaded&&!busy);
    }
    void changeZoom(float factor){Viewport v=videoVisible?playback.viewport():viewer.viewport();v=factor==0?Viewport.FIT:v.withZoom(v.zoom*factor);viewer.applyViewport(v);if(videoVisible)playback.setViewport(v,false);}
    void hideExcept(LinearLayout parent,View keep){
        for(int i=0;i<parent.getChildCount();i++){View child=parent.getChildAt(i);if(child!=keep){fullscreenHidden.put(child,child.getVisibility());child.setVisibility(View.GONE);}}
    }
    void toggleFullscreen(){if(fullscreen)exitFullscreen();else enterFullscreen();}
    void enterFullscreen(){
        if(fullscreen||!videoVisible)return;fullscreen=true;media.hide();oldOrientation=getRequestedOrientation();
        oldSystemUi=getWindow().getDecorView().getSystemUiVisibility();oldWindowFullscreen=(getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_FULLSCREEN)!=0;
        fullscreenHidden.clear();hideExcept(rootLayout,fixedLayout);hideExcept(fixedLayout,frameLayout);hideExcept(frameLayout,imagePanel);
        fixedLayout.setPadding(0,0,0,0);frameLayout.setPadding(0,0,0,0);fixedLayout.getLayoutParams().height=-1;frameLayout.getLayoutParams().height=-1;imagePanel.getLayoutParams().height=-1;rootLayout.requestLayout();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    void exitFullscreen(){
        if(!fullscreen)return;fullscreen=false;media.hide();
        for(Map.Entry<View,Integer> e:fullscreenHidden.entrySet())e.getKey().setVisibility(e.getValue());fullscreenHidden.clear();
        fixedLayout.setPadding(dp(9),dp(8),dp(9),dp(3));frameLayout.setPadding(dp(10),dp(10),dp(10),dp(10));
        fixedLayout.getLayoutParams().height=-2;frameLayout.getLayoutParams().height=-2;imagePanel.getLayoutParams().height=viewHeight();rootLayout.requestLayout();
        getWindow().getDecorView().setSystemUiVisibility(oldSystemUi);if(!oldWindowFullscreen)getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);setRequestedOrientation(oldOrientation);
    }
    @Override public void onBackPressed(){if(fullscreen){exitFullscreen();return;}super.onBackPressed();}
    void chooseSave(){
        if(!loaded||busy)return;
        Viewport v=videoVisible?playback.viewport():viewer.viewport();RectF region=videoVisible&&playback.hasVideoSize()?playback.visibleRegion():viewer.visibleRegion();
        if(v.zoom>1.01f&&region!=null&&(region.width()<.999f||region.height()<.999f)){
            new AlertDialog.Builder(this).setTitle("MP4 kaydet").setMessage("Yakınlaştırılan alan mı, tüm işlenmiş görüntü mü?")
                .setPositiveButton("Görünen alan",(d,w)->prepareVideo(true,1,0,region))
                .setNeutralButton("Tüm görüntü",(d,w)->prepareVideo(true,1,0,null))
                .setNegativeButton("Vazgeç",null).show();
        }else prepareVideo(true,1,0,null);
    }
    void prepareVideo(boolean forSave){if(forSave){chooseSave();return;}prepareVideo(false,viewer.mode,0,null);}
    void prepareVideo(boolean forSave,int mode,int resumeMs){prepareVideo(forSave,mode,resumeMs,null);}
    void prepareVideo(boolean forSave,int mode,int resumeMs,RectF outputRegion){
        if(!loaded||busy)return;final Input in=snapshot();final int targetMode=forSave?1:mode;final int cacheSlot=forSave?3:targetMode;
        final RectF region=outputRegion==null?null:new RectF(outputRegion);
        start(forSave?"MP4 hazırlanıyor…":targetMode==2?"Karşılaştırmalı video hazırlanıyor…":targetMode==0?"Orijinal video hazırlanıyor…":"Filtreli video hazırlanıyor…");
        if(!forSave){playRequested=true;refreshPlayAppearance();}
        // Play a compatible, unaltered H.264/MP4 original directly. Other formats use the verified local decoder/conversion path.
        if(!forSave&&mode==0&&!directOriginalFailed&&in.crop==null&&in.rot==0&&in.speed==1&&in.frameRate==0&&"h264".equals(in.md.codec)&&in.md.container.contains("mp4")&&in.md.width<=1920&&in.md.height<=1080){
            finish("Orijinal video hazır");showPlayback(in.ec.source,0,resumeMs,true);return;
        }
        work.execute(()->{try{
            Recipe selected=resolve(in,engine);Recipe r=targetMode==0?selected.reference():selected;
            if(forSave&&region!=null)r=r.withViewport(region);
            if(!forSave&&targetMode!=2&&(in.md.width>1920||in.md.height>1080))r=r.withHdLimit();
            boolean presentation=targetMode!=0&&in.presentation;
            String key=r.json().toString()+"|presentation="+presentation;
            if(preparedOwner!=in.ec){preparedOwner=in.ec;Arrays.fill(preparedFiles,null);Arrays.fill(preparedKeys,"");}
            File cached=preparedFiles[cacheSlot];
            if(cached==null||!cached.isFile()||!key.equals(preparedKeys[cacheSlot])){
                in.ec.verifyOriginal(engine,(f,l)->report(.08*f,l));
                    String name=forSave?"export-video":targetMode==2?"comparison-video":targetMode==0?"reference-video":"filtered-video";
                    File output=new File(in.ec.dir,name+".mp4");preparedFiles[cacheSlot]=null;preparedKeys[cacheSlot]="";
                    if(output.exists()&&!output.delete())throw new IOException("Eski önizleme dosyası yenilenemedi.");
                    File temporalAudit=new File(in.ec.dir,name+"-temporal.tsv");
                    List<String> command=r.temporalEnabled()?engine.temporalTranscode(in.ec.source,in.md,r,presentation,targetMode==2,rawBitmap.getWidth(),rawBitmap.getHeight(),in.ec.indexBin,output,in.ec.diagnostic,temporalAudit,(f,l)->report(.08+.78*f,l)):
                        engine.transcode(in.ec.source,in.md,r,presentation,targetMode==2,in.ec.indexBin,output,in.ec.diagnostic,(f,l)->report(.08+.78*f,l));
                    int decodedFrames=engine.verifyOutput(output,in.total,new File(in.ec.dir,name+"-metadata.json"),in.ec.diagnostic,(f,l)->report(.9,l));
                    JSONObject details=new JSONObject().put("recipe",r.json()).put("presentation_mask_applied",presentation).put("analysis_frame_zero_based",in.frame).put("ffmpeg_command",new JSONArray(command)).put("decoded_frames",decodedFrames);
                    if(r.temporalEnabled())details.put("requested_temporal_window",r.temporalWindow()).put("effective_temporal_window",engine.lastEffectiveTemporalWindow).put("temporal_log",temporalAudit.getName()).put("temporal_log_digest",EvidenceCase.digest(temporalAudit,engine,null));
                    if(r.restorationEnabled())details.put("restoration_compute_summary",engine.lastComputeStatus).put("restoration_gpu_passes",engine.lastGpuPasses).put("restoration_cpu_passes",engine.lastCpuPasses).put("restoration_gpu_full_checks",engine.lastGpuFull).put("restoration_gpu_sample_checks",engine.lastGpuSamples).put("restoration_gpu_discarded_passes",engine.lastGpuDiscarded).put("restoration_area_fallback_frames",engine.lastRestorationAreaFallbackFrames);
                    if(r.trackingEnabled())details.put("tracking_valid_frames",engine.lastTrackValid).put("tracking_held_frames",in.total-engine.lastTrackValid);
                    if(forSave)details.put("prepared_output_digest",EvidenceCase.digest(output,engine,(f,l)->report(.94+.05*f,"Hazırlanan MP4 hashleniyor")));
                    in.ec.append(targetMode==2?"MP4_COMPARISON_PREPARED":targetMode==0?"MP4_REFERENCE_PREPARED":"MP4_PREPARED",details);
                    preparedFiles[cacheSlot]=output;preparedKeys[cacheSlot]=key;preparedDetails[cacheSlot]=details;
            }
            File file=preparedFiles[cacheSlot];final boolean multiApplied=r.temporalRequested(),tracked=r.trackingEnabled(),restored=r.restorationEnabled();final String restorationLabel=restored?Restoration.label(r.profiles):"";
            final JSONObject details=preparedDetails[cacheSlot];final int valid=tracked?details.optInt("tracking_valid_frames",0):0;final int areaFallback=restored?details.optInt("restoration_area_fallback_frames",0):0;
            postUi(()->{
                finish(targetMode==2?"Karşılaştırma hazır":targetMode==0?"Orijinal MP4 hazır":"Filtreli MP4 hazır");
                String restorationStatus=restored?"Kurtarma: "+restorationLabel+(areaFallback>0?" → Wiener (alan sınırı; "+areaFallback+"/"+in.total+" kare)":"")+" • "+details.optString("restoration_compute_summary"):"";
                String trackingStatus=tracked?"Takip: "+valid+"/"+in.total+" kare doğrulandı"+(valid<in.total?" • "+(in.total-valid)+" karede son konum sabit":""):"";
                if(forSave){
                    if(areaFallback>0)Toast.makeText(this,areaFallback+" karede alan sınırı nedeniyle Wiener kullanıldı.",Toast.LENGTH_LONG).show();
                    Runnable export=()->{requestPreview(false,true);pendingSave=file;pendingSaveDetails=details;Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("video/mp4");intent.putExtra(Intent.EXTRA_TITLE,presentation?"Net-Goruntu-Sunum-Maskeli.mp4":"Net-Goruntu-Islenmis.mp4");startActivityForResult(intent,SAVE);};
                    if(tracked&&valid<in.total)new AlertDialog.Builder(this).setTitle("Hedef takibi kesildi").setMessage(trackingStatus+". Takip kaybı olan karelerde son doğrulanmış alan korunur, çok kare birleştirme yapılmaz. Tüm kareler çıktıda kalır; takip durumu işlem günlüğündedir.").setPositiveButton("Yine de kaydet",(d,q)->export.run()).setNegativeButton("Vazgeç",null).show();
                    else export.run();
                }else{
                    showPlayback(file,targetMode,resumeMs,false,multiApplied);
                    if(tracked||restored){comparisonInfo.setVisibility(View.VISIBLE);comparisonInfo.setText((tracked?trackingStatus:"")+(tracked&&restored?" • ":"")+restorationStatus);if(tracked&&valid<in.total)Toast.makeText(this,"Takip kaybı olan karelerde son alan sabit tutulur.",Toast.LENGTH_LONG).show();}
                }
            });
        }catch(Exception|OutOfMemoryError e){postUi(()->fail(e instanceof Exception?(Exception)e:new IOException("Cihaz bellek sınırı aşıldı.")));}});
    }
    void showPlayback(File file,int mode,int resumeMs,boolean direct){showPlayback(file,mode,resumeMs,direct,false);}
    void showPlayback(File file,int mode,int resumeMs,boolean direct,boolean multiApplied){
        if(!file.isFile()){updatePlayColor(false);Toast.makeText(this,"Video bulunamadı.",Toast.LENGTH_SHORT).show();return;}
        setViewMode(mode);viewer.setVisibility(View.INVISIBLE);returnFrame.setVisibility(View.VISIBLE);playbackLabels.setVisibility(View.VISIBLE);
        comparisonInfo.setText("Video oynatımı");videoVisible=true;videoMode=mode;playingDirect=direct;playRequested=true;refreshPlayAppearance();
        playbackLeft.setText(mode==1?(maskPresentation?"SUNUM / MASKELİ":multiApplied?"ÇOK KARE":"İŞLENMİŞ"):"ORİJİNAL");playbackRight.setText(maskPresentation?"SUNUM / MASKELİ":multiApplied?"ÇOK KARE":"İŞLENMİŞ");playbackRight.setVisibility(mode==2?View.VISIBLE:View.GONE);
        position.setText((mode==2?"Orijinal + İşlenmiş":mode==0?"Orijinal video":"Filtreli video")+(resumeMs>0?" • Oynatılıyor":" • Baştan oynatılıyor"));
        playback.open(file,mode,resumeMs,viewer.viewport());
    }
    void stopPlayback(){
        if(!videoVisible)return;videoVisible=false;playingDirect=false;media.hide();viewer.applyViewport(playback.viewport());playback.close();returnFrame.setVisibility(View.GONE);playbackLabels.setVisibility(View.GONE);viewer.setVisibility(View.VISIBLE);exitFullscreen();updateFrameText();updatePlayColor(false);
    }
    @Override protected void onPause(){if(playback!=null){media.hide();playback.hostPause();}ui.removeCallbacks(checkpointTask);checkpointNow();super.onPause();}
    @Override protected void onResume(){super.onResume();if(playback!=null)playback.hostResume();}
    void savePrepared(Uri target,File file,JSONObject details){
        if(!file.isFile()||!loaded||busy)return;final EvidenceCase ec=evidence;start("MP4 ve kaynak doğrulanıyor…");
        work.execute(()->{try{
            if(details==null)throw new IOException("İşlem reçetesi eksik; MP4 yeniden hazırlanmalı.");
            ec.verifyOriginal(engine,(f,l)->report(.15*f,l));
            JSONObject result;
            try{result=ec.copyToUri(file,target,engine,(f,l)->report(.15+.7*f,l),details.getJSONObject("prepared_output_digest"));}
            catch(Exception transferError){
                if(transferError instanceof SecurityException){preparedFiles[3]=null;preparedKeys[3]="";}
                try{ec.append("MP4_TRANSFER_INCOMPLETE",new JSONObject().put("local_mp4_preserved",file.isFile()).put("target_may_be_partial",true).put("reason",String.valueOf(transferError.getMessage())));}catch(Exception logError){transferError.addSuppressed(logError);}
                throw new IOException("Aktarım tamamlanmadı; hedefte eksik dosya kalmış olabilir. Yerel MP4 kopyası korundu. Kaydet ile yeniden deneyin. "+transferError.getMessage(),transferError);
            }
            ec.append("MP4_EXPORTED",result);
            final boolean verified=result.optBoolean("destination_readback_sha256_verified",false);
            report(.9,"İmzalı doğrulama kaydı oluşturuluyor");
            File receipt;
            try{receipt=ec.verificationReceipt(file,result,details,engine);}
            catch(Exception receiptError){postUi(()->{finish("MP4 kaydedildi • doğrulama kaydı oluşmadı");new AlertDialog.Builder(this).setTitle("MP4 kaydedildi").setMessage("Video kaydedildi ancak doğrulama kaydı oluşturulamadı: "+receiptError.getMessage()).setPositiveButton("Tamam",null).show();});return;}
            postUi(()->{
                getPreferences(MODE_PRIVATE).edit().putString("last_receipt",receipt.getName()).apply();finish(verified?"MP4 ve doğrulama hazır":"MP4 aktarıldı • hedef hash doğrulanamadı");
                new AlertDialog.Builder(this).setTitle("MP4 kaydedildi").setMessage((verified?"Hedefin SHA-256 ve SHA-512 değerleri doğrulandı. ":"Hedef tekrar okunamadı; hedef dosyanın bütünlüğü ayrıca doğrulanmalıdır. ")+"Kaynak ve MP4 hashleri, işlem reçetesi, imzalı günlük cihazda saklandı. Doğrulama kaydını da telefonunuza veya Drive'a kaydetmek ister misiniz? Daha sonra Kaydet'e uzun basabilirsiniz.")
                        .setPositiveButton("Doğrulama kaydını kaydet",(d,w)->pickReceipt(receipt)).setNegativeButton("Şimdi değil",null).show();
            });
        }catch(Exception e){postUi(()->fail(e));}});
    }
    void exportLastReceipt(){
        if(busy)return;String name=getPreferences(MODE_PRIVATE).getString("last_receipt","");
        if(name.isEmpty()||name.contains("/")||name.contains("\\")){Toast.makeText(this,"Henüz doğrulama kaydı yok.",Toast.LENGTH_SHORT).show();return;}
        File file=new File(new File(getFilesDir(),"verification"),name);
        if(!file.isFile()){Toast.makeText(this,"Doğrulama kaydı bulunamadı.",Toast.LENGTH_SHORT).show();return;}pickReceipt(file);
    }
    void pickReceipt(File file){
        pendingReceipt=file;Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/zip");intent.putExtra(Intent.EXTRA_TITLE,file.getName());startActivityForResult(intent,SAVE_RECEIPT);
    }
    void saveReceiptTo(Uri target,File file){
        if(busy||!file.isFile())return;start("Doğrulama kaydı aktarılıyor…");
        work.execute(()->{try{
            JSONObject result=EvidenceCase.transfer(this,file,target,engine,(f,l)->report(f,l));
            boolean verified=result.optBoolean("destination_readback_sha256_verified",false);
            postUi(()->finish(verified?"Doğrulama kaydı kaydedildi ve doğrulandı":"Doğrulama kaydı aktarıldı • hedef hash okunamadı"));
        }catch(Exception e){postUi(()->fail(new IOException("Doğrulama aktarımı tamamlanmadı; hedef eksik olabilir. Yerel kayıt korundu. "+e.getMessage(),e)));}});
    }
    static void removeTree(File f)throws IOException{if(f.isDirectory()&&!java.nio.file.Files.isSymbolicLink(f.toPath())){File[] children=f.listFiles();if(children!=null)for(File child:children)removeTree(child);}if(f.exists()&&!f.delete())throw new IOException("Geçici dosya silinemedi: "+f.getName());}
    void postUi(Runnable task){ui.post(()->{if(!destroyed)task.run();});}
    @Override public void onDestroy(){stopPlayback();if(playback!=null)playback.dispose();destroyed=true;ui.removeCallbacksAndMessages(null);engine.cancel();previewEngine.cancel();work.execute(()->{try{if(evidence!=null)evidence.pruneDerived();}catch(IOException ignored){}});super.onDestroy();}
}

