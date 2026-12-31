package com.neuropilot.assistant;

import android.graphics.Bitmap;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.neuropilot.core.VisionPolicy;
import java.util.ArrayList;
import java.util.Locale;

/** Blocking methods: call only on a worker. Input bitmap belongs to the caller. */
final class LocalVision {
    private LocalVision(){}
    static String text(Bitmap bitmap,boolean hindi)throws Exception {
        TextRecognizer engine=hindi?TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build()):TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try{return Tasks.await(engine.process(InputImage.fromBitmap(bitmap,0))).getText();}finally{engine.close();}
    }
    static ImageLabeler newLabeler(){return ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold((float)VisionPolicy.MIN_CONFIDENCE).build());}
    static String labels(ImageLabeler engine,Bitmap bitmap)throws Exception {
        var results=Tasks.await(engine.process(InputImage.fromBitmap(bitmap,0)));
        var candidates=new ArrayList<VisionPolicy.Label>();for(var label:results)candidates.add(new VisionPolicy.Label(label.getText(),label.getConfidence()));
        var output=new StringBuilder();for(var label:VisionPolicy.labels(candidates)){if(output.length()>0)output.append('\n');output.append(label.text()).append(" · ").append(String.format(Locale.ROOT,"%.0f%%",label.confidence()*100));}
        return output.toString();
    }
}
