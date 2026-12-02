package ink.satz;

import java.util.Map;

/**
 * Personal key centres for the touch decoder: where this person's confirmed taps land on every key of one
 * keyboard profile, estimated from the touch histograms in the encrypted Vault. Immutable.
 * A key's centre is its mean tap offset. While a key has few taps it is pulled towards the mean of the keys
 * around it, and those towards the mean of all keys, so a rarely typed key follows the thumb that reaches it.
 * In these means every key counts at most once however often it was typed, so one key cannot move the others far.
 * Only the centres move; the spread of the key model stays as tuned for the decoder. Scaling it with the person's
 * own tap scatter added little on dev and would shift the cost scale other decisions are calibrated on.
 * The rule and its constants were chosen on the dev writers of app/everyday/touch_personal.py only.
 */
final class TouchModel {
    /** Fewer confirmed taps than this give no model. */
    static final int MIN_TAPS=100;
    /** A key follows its own taps with weight n/(n+KEY_PRIOR) and counts in the means of other keys with weight n/(n+KEY_WEIGHT). */
    static final double KEY_PRIOR=16,KEY_WEIGHT=4;
    /** The mean of all keys is held at the key centre by ALL_PRIOR keys, the mean around a key at the mean of all keys by NEAR_PRIOR keys. */
    static final double ALL_PRIOR=3,NEAR_PRIOR=1;
    /** Keys closer than this many key widths and rows count as surrounding; a centre never moves further than MAX. */
    static final double NEAR=1.6,MAX_X=.5,MAX_Y=.4;

    /** Personal centre minus key centre per TouchDecoder.SYMBOLS index, in key widths and key heights. */
    final float[] dx=new float[TouchDecoder.SYMBOLS.length()],dy=new float[TouchDecoder.SYMBOLS.length()];
    final int taps;
    private TouchModel(int taps){this.taps=taps;}

    /**
     * histograms: letter → cols×rows counts, row-major, of tap offsets within ±extent key widths and key heights
     * around the key centre (Insights.KeyStats). Letters outside the layout are ignored. Null without enough taps.
     */
    static TouchModel of(Map<String,float[]> histograms,int cols,int rows,float extent,boolean german,boolean umlautKeys){
        LetterGeometry g=LetterGeometry.of(german,umlautKeys);
        LetterGeometry.Row[] layout={g.top,g.middle,g.bottom};
        int size=TouchDecoder.SYMBOLS.length();
        double[] n=new double[size],meanX=new double[size],meanY=new double[size],keyX=new double[size];
        int[] keyRow=new int[size];java.util.Arrays.fill(keyRow,-1);
        double total=0,all=ALL_PRIOR,allX=0,allY=0;
        double[] weight=new double[size];
        for(int r=0;r<3;r++)for(int i=0;i<layout[r].letters.length();i++){
            char letter=layout[r].letters.charAt(i);int s=TouchDecoder.SYMBOLS.indexOf(letter);
            keyRow[s]=r;keyX[s]=(layout[r].sideWeight+(i+.5)*LetterGeometry.LETTER_WEIGHT)/layout[r].totalWeight()*g.top.totalWeight();
            float[] bins=histograms.get(String.valueOf(letter));
            if(bins==null||bins.length!=cols*rows)continue;
            double sumX=0,sumY=0;
            for(int b=0;b<bins.length;b++){
                float count=bins[b];if(!(count>0))continue;
                n[s]+=count;sumX+=count*((b%cols+.5)*(2*extent/cols)-extent);sumY+=count*((b/cols+.5)*(2*extent/rows)-extent);
            }
            if(n[s]>0){
                meanX[s]=sumX/n[s];meanY[s]=sumY/n[s];total+=n[s];
                weight[s]=n[s]/(n[s]+KEY_WEIGHT);all+=weight[s];allX+=weight[s]*meanX[s];allY+=weight[s]*meanY[s];
            }
        }
        if(total<MIN_TAPS)return null;
        allX/=all;allY/=all;
        TouchModel model=new TouchModel((int)total);
        for(int s=0;s<size;s++){
            if(keyRow[s]<0)continue;
            double near=NEAR_PRIOR,nearX=NEAR_PRIOR*allX,nearY=NEAR_PRIOR*allY;
            for(int q=0;q<size;q++){
                if(q==s||keyRow[q]<0||Math.hypot(keyX[s]-keyX[q],keyRow[s]-keyRow[q])>=NEAR)continue;
                near+=weight[q];nearX+=weight[q]*meanX[q];nearY+=weight[q]*meanY[q];
            }
            double x=(n[s]*meanX[s]+KEY_PRIOR*nearX/near)/(n[s]+KEY_PRIOR),y=(n[s]*meanY[s]+KEY_PRIOR*nearY/near)/(n[s]+KEY_PRIOR);
            model.dx[s]=(float)Math.max(-MAX_X,Math.min(MAX_X,x));model.dy[s]=(float)Math.max(-MAX_Y,Math.min(MAX_Y,y));
        }
        return model;
    }
}
