package com.neuropilot.core;

import static com.neuropilot.core.FusionWindow.*;
import static com.neuropilot.core.FusionWindow.Result.*;
import static com.neuropilot.core.FusionWindow.Source.*;

public final class FusionWindowTest {
    private static int count;
    private static void check(Result expected, Result actual) {
        if (actual != expected) throw new AssertionError(expected + " != " + actual);
        count++;
    }
    public static void main(String[] args) {
        for (Source sensor : new Source[]{HAND,EYE}) {
            for (int tile=0; tile<4; tile++) {
                for (boolean voiceFirst : new boolean[]{true,false}) {
                    var window = new FusionWindow(sensor, 100);
                    var first = new Event(voiceFirst ? VOICE : sensor,tile,105,-1);
                    var second = new Event(voiceFirst ? sensor : VOICE,tile,3105,0.65);
                    check(WAITING, window.accept(first,110));
                    check(IGNORED, window.accept(first,112));
                    check(IGNORED, window.accept(new Event(VISION,tile,113,1),114));
                    check(MATCH, window.accept(second,3105));
                    check(IGNORED, window.accept(second,3105));
                }
            }
        }
        var start = new Event(VOICE,0,100,-1);
        for (Event invalid : new Event[]{new Event(HAND,1,100,1),new Event(VOICE,2,100,1),
                new Event(EYE,0,100,1),new Event(HAND,0,99,1),new Event(HAND,0,101,1),
                new Event(HAND,4,100,1),new Event(HAND,0,100,Double.NaN),new Event(HAND,0,100,.64),
                new Event(HAND,0,100,1.1),null}) {
            var w = new FusionWindow(HAND,100);
            check(WAITING,w.accept(start,100));
            check(REJECTED,w.accept(invalid,100));
            check(IGNORED,w.accept(start,100));
        }
        var w = new FusionWindow(HAND,100);
        check(WAITING,w.accept(start,100));
        check(REJECTED,w.accept(new Event(HAND,0,3101,-1),3101));
        check(REJECTED,new FusionWindow(HAND,100).accept(start,15101));
        check(REJECTED,new FusionWindow(HAND,100).accept(start,3101));
        w = new FusionWindow(HAND,100);
        w.cancel();
        check(IGNORED,w.accept(start,100));
        System.out.println(count + " timed fusion checks passed");
    }
}
