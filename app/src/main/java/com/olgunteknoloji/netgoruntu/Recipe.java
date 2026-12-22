package com.olgunteknoloji.netgoruntu;

import android.graphics.RectF;
import org.json.*;
import java.util.*;

/** Non-destructive, immutable processing recipe; exact FFmpeg filter strings are exported. */
final class Recipe {
    final int brightness,contrast,gamma,sharpness,noise,rotation; final boolean gray,normalize,deinterlace;
    final RectF crop,outputViewport; final Perspective perspective; final ArrayList<RectF> masks; final int first,last; final boolean hdLimit; final double speed; final int profiles,frameRate,trackAnchor,computeMode;
    Recipe(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint,int rot,RectF area,List<RectF> masks,int first,int last,boolean hd){
        this(b,c,g,s,n,gray,norm,deint,rot,area,masks,first,last,hd,1.0,0);
    }
    Recipe(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint,int rot,RectF area,List<RectF> masks,int first,int last,boolean hd,double speed,int profiles){
        this(b,c,g,s,n,gray,norm,deint,rot,area,masks,first,last,hd,speed,profiles,null);
    }
    Recipe(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint,int rot,RectF area,List<RectF> masks,int first,int last,boolean hd,double speed,int profiles,RectF viewport){
        this(b,c,g,s,n,gray,norm,deint,rot,area,masks,first,last,hd,speed,profiles,viewport,0);
    }
    Recipe(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint,int rot,RectF area,List<RectF> masks,int first,int last,boolean hd,double speed,int profiles,RectF viewport,int fps){
        this(b,c,g,s,n,gray,norm,deint,rot,area,masks,first,last,hd,speed,profiles,viewport,fps,null);
    }
    Recipe(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint,int rot,RectF area,List<RectF> masks,int first,int last,boolean hd,double speed,int profiles,RectF viewport,int fps,Perspective perspective){
        this(b,c,g,s,n,gray,norm,deint,rot,area,masks,first,last,hd,speed,profiles,viewport,fps,perspective,-1,ComputeBackend.AUTO);
    }
    private Recipe(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint,int rot,RectF area,List<RectF> masks,int first,int last,boolean hd,double speed,int profiles,RectF viewport,int fps,Perspective perspective,int trackAnchor,int computeMode){
        this.computeMode=computeMode;this.trackAnchor=trackAnchor;this.perspective=perspective;
        outputViewport=viewport==null?null:new RectF(viewport);frameRate=PlaybackTiming.rate(fps);
        brightness=b;contrast=c;gamma=g;sharpness=s;noise=n;this.gray=gray;normalize=norm;deinterlace=deint;rotation=rot;crop=area==null?null:new RectF(area);this.masks=new ArrayList<>();for(RectF r:masks)this.masks.add(new RectF(r));this.first=first;this.last=last;hdLimit=hd;this.speed=PlaybackTiming.speed(speed);this.profiles=profiles;
    }
    Recipe withComputeMode(int mode){return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,crop,masks,first,last,hdLimit,speed,profiles,outputViewport,frameRate,perspective,trackAnchor,mode);}
    Recipe withViewport(RectF viewport){
        return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,crop,masks,first,last,hdLimit,speed,profiles,viewport,frameRate,perspective,trackAnchor,computeMode);
    }
    Recipe withHdLimit(){
        return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,crop,masks,first,last,true,speed,profiles,outputViewport,frameRate,perspective,trackAnchor,computeMode);
    }
    Recipe withTiming(double speed,int fps){
        return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,crop,masks,first,last,hdLimit,speed,profiles,outputViewport,fps,perspective,trackAnchor,computeMode);
    }
    Recipe withPerspective(Perspective p){return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,crop,masks,first,last,hdLimit,speed,profiles,outputViewport,frameRate,p,trackAnchor,computeMode);}
    /** Geometry and playback speed are shared for a fair comparison; no enhancement or mask is applied. */
    Recipe reference(){
        return new Recipe(0,0,0,0,0,false,false,false,rotation,crop,Collections.emptyList(),first,last,hdLimit,speed,trackingEnabled()?TargetTrack.FLAG:0,null,frameRate,null,trackAnchor,computeMode);
    }
    String comparisonGraph(boolean presentation,String timing){
        // Limit only the temporary preview composite, never the exported processed video.
        String fit="scale=w=min(960\\,iw):h=min(1080\\,ih):force_original_aspect_ratio=decrease:force_divisible_by=2,format=yuv420p";
        return "[0:v:0]split=2[raw][filtered];[raw]"+reference().graph(false,true)+","+fit+"[left];[filtered]"+graph(presentation,true)+","+fit+"[right];[left][right]hstack=inputs=2:shortest=0,"+timing+"[comparison]";
    }
    boolean temporalRequested(){return (profiles&TemporalFusion.FLAG)!=0;}
    boolean trackingEnabled(){return crop!=null&&trackAnchor>=0&&(profiles&TargetTrack.FLAG)!=0;}
    Recipe withTracking(int anchor){return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,crop,masks,first,last,hdLimit,speed,profiles|TargetTrack.FLAG,outputViewport,frameRate,perspective,anchor,computeMode);}
    Recipe forTrackedStream(){return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,null,Collections.emptyList(),first,last,hdLimit,speed,profiles&~TargetTrack.FLAG,outputViewport,frameRate,perspective,-1,computeMode);}
    boolean restorationEnabled(){return Restoration.enabled(profiles,sharpness);}
    boolean rawPipeline(){return temporalRequested()||restorationEnabled();}
    boolean temporalEnabled(){return rawPipeline()||trackingEnabled();}
    int temporalRadius(){return temporalRequested()?TemporalFusion.radius(profiles):0;}
    int temporalWindow(){return temporalRadius()*2+1;}
    boolean superEnabled(){return temporalRequested()&&(profiles&SuperResolution.FLAG)!=0;}
    boolean localSuperEnabled(){return superEnabled()&&(profiles&SuperResolution.LOCAL)!=0&&crop!=null&&masks.isEmpty();}
    Recipe processingStream(){return localSuperEnabled()?forTrackedStream():this;}
    int sampleScale(){return superEnabled()?2:1;}
    static int evenFloor(float v,int dimension){return ((int)Math.floor((v*(double)dimension+.001)/2))*2;}
    Recipe alignCrop(int w,int h){
        if(crop==null)return this;
        int x=Math.max(0,Math.min(w-2,evenFloor(crop.left,w))),y=Math.max(0,Math.min(h-2,evenFloor(crop.top,h)));
        int cw=Math.max(2,Math.min((w-x)&~1,evenFloor(crop.width(),w))),ch=Math.max(2,Math.min((h-y)&~1,evenFloor(crop.height(),h)));
        return new Recipe(brightness,contrast,gamma,sharpness,noise,gray,normalize,deinterlace,rotation,
            new RectF(x/(float)w,y/(float)h,(x+cw)/(float)w,(y+ch)/(float)h),masks,first,last,hdLimit,speed,profiles,outputViewport,frameRate,perspective,trackAnchor,computeMode);
    }
    String temporalComparisonGraph(boolean presentation,String timing){
        // Both raw center and reconstructed frame have identical timestamp and geometry.
        String fit="scale=w=min(960\\,iw):h=min(1080\\,ih):force_original_aspect_ratio=decrease:force_divisible_by=2,format=yuv420p";
        return "[0:v:0]"+reference().graph(false,true,false)+","+fit+"[left];[0:v:1]"+graph(presentation,true,false)+","+fit+"[right];[left][right]hstack=inputs=2:shortest=0,"+timing+"[comparison]";
    }
    static String f(double v){return String.format(Locale.US,"%.6f",v);}
    static String coord(float v){return String.format(Locale.US,"%.9f",v);}
    static String rect(RectF r) {return "crop=w=max(2\\,trunc((iw*"+coord(r.width())+"+0.001)/2)*2):h=max(2\\,trunc((ih*"+coord(r.height())+"+0.001)/2)*2):x=trunc((iw*"+coord(r.left)+"+0.001)/2)*2:y=trunc((ih*"+coord(r.top)+"+0.001)/2)*2";}
    String graph(boolean presentation,boolean clip){return graph(presentation,clip,true);}
    String graph(boolean presentation,boolean clip,boolean includeDeinterlace){
        ArrayList<String> a=new ArrayList<>();
        if(deinterlace&&includeDeinterlace)a.add("bwdif=mode=send_frame:parity=auto:deint=interlaced");
        boolean detail=DetailMode.active(profiles)||sharpness>0||restorationEnabled(),text=DetailMode.textual(profiles);
        // The selected ROI must drive the tonal stretch; do not normalize the background first.
        // Masked presentation copies keep full-image processing to retain original mask geometry.
        boolean earlyCrop=detail&&crop!=null&&(!presentation||masks.isEmpty());
        if(earlyCrop)a.add(rect(crop));
        if(detail){
            // Restore spatial samples before contrast expansion; use a higher precision luma
            // intermediate so negative lobes do not clip prematurely at each stage.
            a.add("format=yuv444p16le");
            if(noise>0)a.add("hqdn3d="+f(noise/90.0)+":"+f(noise/18.0)+":0.000001:0.000001");
            // Backprojection already restores the optical model; do not stack
            // the old native-pixel inverse on the larger reconstructed grid.
            if(!superEnabled()&&!restorationEnabled())DetailMode.sharpen(a,profiles,sharpness,noise);
            // Tonal stretching is bounded, even when Normalize/Contrast are both selected.
            if(text||normalize){
                a.add("normalize=smoothing=0:independence=0:blackpt=0x181818:whitept=0xe7e7e7:strength="+(normalize?"0.58":"0.48"));
            }
            a.add("format=yuv444p");
            if(brightness!=0||contrast!=0||gamma!=0)a.add("eq=brightness="+f(brightness/100.0)+":contrast="+f(Math.pow(2,contrast/100.0))+":gamma="+f(Math.pow(2,gamma/100.0)));
        }else{
            if(brightness!=0||contrast!=0||gamma!=0)a.add("eq=brightness="+f(brightness/100.0)+":contrast="+f(Math.pow(2,contrast/100.0))+":gamma="+f(Math.pow(2,gamma/100.0)));
            if(normalize)a.add("normalize=smoothing=0:independence=0:strength=1");
            if(noise>0)a.add("hqdn3d="+f(noise/12.5)+":"+f(noise/18.75)+":0.000001:0.000001");
            if(sharpness>0){a.add("unsharp=5:5:"+f(sharpness/85.0)+":5:5:0");a.add("cas=strength="+f(sharpness/115.0)+":planes=1");a.add("unsharp=3:3:"+f(sharpness/185.0)+":3:3:0");}
        }
        if(gray)a.add("format=gray");
        if(presentation)for(RectF r:masks)a.add("drawbox=x=iw*"+f(r.left)+":y=ih*"+f(r.top)+":w=max(1\\,iw*"+f(r.width())+"):h=max(1\\,ih*"+f(r.height())+"):color=black:t=fill");
        if(crop!=null&&!earlyCrop)a.add(rect(crop));
        if(perspective!=null){a.add("format=yuv444p");a.add(perspective.graph());}
        if(rotation==90)a.add("transpose=clock");else if(rotation==180){a.add("hflip");a.add("vflip");}else if(rotation==270)a.add("transpose=cclock");
        if(outputViewport!=null)a.add(rect(outputViewport));
        if(clip&&hdLimit)a.add("scale=w=min(1920\\,iw):h=min(1080\\,ih):force_original_aspect_ratio=decrease:force_divisible_by=2");
        if(clip)a.add("pad=ceil(iw/2)*2:ceil(ih/2)*2");
        return a.isEmpty()?"null":String.join(",",a);
    }
    JSONObject json() throws JSONException {
        JSONObject j=new JSONObject().put("brightness",brightness).put("contrast",contrast).put("gamma",gamma).put("sharpness",sharpness).put("noise_reduction",noise).put("grayscale",gray).put("normalize",normalize).put("deinterlace",deinterlace).put("rotation_clockwise",rotation).put("start_frame_zero_based",first).put("end_frame_inclusive_zero_based",last).put("limit_1080p",hdLimit).put("speed",speed).put("base_frame_rate",frameRate).put("timing_mode",frameRate==0?"source_timestamps":"sequential_source_frames").put("selected_profiles",profiles).put("blur_model",restorationEnabled()?"bounded_wiener_rl_psf":superEnabled()?"pixel_footprint_and_bounded_optical_psf":DetailMode.active(profiles)?"regularized_triangular_psf":"none").put("blur_model_width_px",restorationEnabled()||!superEnabled()&&DetailMode.active(profiles)?DetailMode.blurSize(profiles):0).put("blur_hint_px",DetailMode.active(profiles)?DetailMode.blurSize(profiles):0).put("blur_model_direction",DetailMode.active(profiles)?DetailMode.directionLabel(profiles):"none").put("temporal_requested",temporalRequested()).put("temporal_model",temporalRequested()?TemporalFusion.MODEL:"none").put("temporal_window_max",temporalWindow()).put("temporal_memory_policy","largest_safe_odd_window_15_9_5_3_no_resolution_reduction_v1").put("temporal_pts_resolution_us",temporalEnabled()?100:0).put("temporal_luma_only",temporalEnabled()).put("super_resolution_model",superEnabled()?SuperResolution.MODEL:"none").put("reconstruction_grid_scale",sampleScale()).put("local_super_resolution",localSuperEnabled()).put("local_context_rule",localSuperEnabled()?(trackingEnabled()?"tracked_even_native_crop_context_up_to_80px_v2":"even_native_crop_context_up_to_80px_v1"):"none").put("resolved_direction_both_honored",true).put("temporal_pre_deinterlace",temporalEnabled()&&deinterlace).put("generative_ai",false).put("preview_filtergraph",processingStream().graph(false,false,false)).put("mp4_filtergraph_unmasked",processingStream().graph(false,true,!temporalEnabled())).put("mp4_filtergraph_presentation",processingStream().graph(true,true,!temporalEnabled()));
        j.put("restoration_requested",Restoration.label(profiles)).put("restoration_enabled",restorationEnabled());
        if(restorationEnabled())j.put("restoration_model",Restoration.MODEL).put("restoration_backend_requested",ComputeBackend.label(computeMode)).put("restoration_backend","signed_q10_cpu_or_gles31").put("restoration_gpu_validation",ComputeBackend.validationPolicy(computeMode)).put("restoration_auto_gpu_min_pixels",ComputeBackend.MIN_GPU_PIXELS).put("restoration_auto_gpu_policy","4_direction_median_transfer_included; 15_percent_margin; area_dependent_128_or_256; reuse_verified_measurement_5min_same_renderer_and_stable_known_thermal").put("restoration_thermal_policy","android_10_plus_if_available; severe_gpu_to_cpu; critical_restore_abort; android_9_unknown").put("restoration_wiener_frequency_samples",Restoration.FREQ).put("restoration_wiener_tile_px",Restoration.TILE).put("wiener_lambda",Restoration.lambda(sharpness,noise,DetailMode.diagonal(profiles)==0&&DetailMode.axes(profiles)==(DetailMode.HORIZONTAL|DetailMode.VERTICAL))).put("rl_iterations",Restoration.iterations(sharpness)).put("rl_max_working_roi_pixels",Restoration.RL_MAX_PIXELS).put("restoration_quality_gate","forward_psf_residual_plus_flat_penalty_not_recognition").put("restoration_auto_large_roi","wiener_only").put("restoration_manual_rl_large_roi","wiener_with_explicit_area_fallback").put("restoration_area_basis","actual_roi_pixels_after_2x_sampling").put("restoration_after_multiframe",true);
        j.put("temporal_adaptive",(profiles&TemporalFusion.ADAPTIVE)!=0&&temporalRequested()).put("tracking_enabled",trackingEnabled());
        if(trackingEnabled())j.put("tracking_model",TargetTrack.MODEL).put("tracking_anchor_zero_based",trackAnchor).put("tracking_loss_policy","hold_last_verified_crop; no relock; no temporal fusion or advanced restoration on lost frames").put("tracked_stream_filtergraph",forTrackedStream().graph(false,true,false));
        if(perspective!=null)j.put("perspective_normalized_tl_tr_br_bl",perspective.json());if(crop!=null)j.put("crop_normalized",rectJson(crop));if(outputViewport!=null)j.put("output_viewport_normalized",rectJson(outputViewport));
        JSONArray m=new JSONArray();for(RectF r:masks)m.put(rectJson(r));j.put("presentation_masks_normalized",m);return j;
    }
    static JSONObject rectJson(RectF r)throws JSONException{return new JSONObject().put("left",r.left).put("top",r.top).put("right",r.right).put("bottom",r.bottom);}
}

