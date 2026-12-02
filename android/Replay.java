package lab.keyboard;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Offline shell benchmark with the same lexical probabilities and GRU as the host. */
public final class Replay {
    final String[] words;
    final double[] base, broad, decay, mass, scores;
    final int[] surface, offsets, successors;
    final long[] keys;

    Replay(String directory) throws IOException {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(directory+"/lex.bin")))) {
            int n=in.readInt();
            words=new String[n]; base=new double[n]; broad=new double[n]; scores=new double[n];
            for(int i=0;i<n;i++) {
                byte[] data=new byte[in.readInt()]; in.readFully(data);
                words[i]=new String(data,StandardCharsets.UTF_8);
            }
            for(int i=0;i<n;i++) base[i]=in.readDouble();
            for(int i=0;i<n;i++) broad[i]=in.readDouble();
            surface=new int[in.readInt()];
            for(int i=0;i<surface.length;i++)surface[i]=in.readInt();
            int contexts=in.readInt(), count=in.readInt();
            keys=new long[contexts]; decay=new double[contexts]; offsets=new int[contexts+1];
            successors=new int[count];mass=new double[count];
            for(int i=0;i<contexts;i++) {
                keys[i]=in.readLong();decay[i]=in.readDouble();int size=in.readInt();
                offsets[i+1]=offsets[i]+size;
                for(int j=offsets[i];j<offsets[i+1];j++)successors[j]=in.readInt();
                for(int j=offsets[i];j<offsets[i+1];j++)mass[j]=in.readDouble();
            }
        }
    }

    void context(int a,int b,float[] logits) {
        int bi=b<0?-1:Arrays.binarySearch(keys,(long)b);
        int tri=(a<0||b<0)?-1:Arrays.binarySearch(keys,((long)(a+1)<<32)|b);
        double d1=bi<0?1:decay[bi],d2=tri<0?1:decay[tri];
        for(int i=0;i<base.length;i++) scores[i]=.75*(.82*d1*d2*base[i]+.18*broad[i]);
        if(bi>=0)add(bi,.75*.82*d2);
        if(tri>=0)add(tri,.75*.82);
        double max=-Double.MAX_VALUE,sum=0;
        for(int i=2;i<logits.length;i++) max=Math.max(max,logits[i]);
        for(int i=2;i<logits.length;i++) sum+=Math.exp(logits[i]-max);
        for(int i=2;i<logits.length;i++) scores[surface[i-2]]+=.25*Math.exp(logits[i]-max)/sum;
    }
    void add(int context,double scale) {
        for(int j=offsets[context];j<offsets[context+1];j++) scores[successors[j]]+=scale*mass[j];
    }
    String query(String prefix) {
        int from=Arrays.binarySearch(words,prefix);
        if(from<0)from=-from-1;
        int[] best={-1,-1,-1};
        for(int i=from;i<words.length && words[i].startsWith(prefix);i++) {
            if(scores[i]<=0)continue;
            for(int j=0;j<3;j++)if(best[j]<0 || scores[i]>scores[best[j]]) {
                for(int k=2;k>j;k--)best[k]=best[k-1];
                best[j]=i;break;
            }
        }
        StringJoiner out=new StringJoiner(",");
        for(int id:best)if(id>=0)out.add(""+id);
        return out.toString();
    }
    static double percentile(ArrayList<Long> ns,double q) {
        Collections.sort(ns);
        return ns.get((int)Math.ceil(ns.size()*q)-1)/1e6;
    }
    static int pssKiB() throws IOException {
        try(BufferedReader br=new BufferedReader(new FileReader("/proc/self/smaps_rollup"))){
            for(String s;(s=br.readLine())!=null;)if(s.startsWith("Pss:"))return Integer.parseInt(s.trim().split("\\s+")[1]);
        }
        return -1;
    }
    static int[][] specialistMap(String dir) throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(dir+"/specialist-map.bin")))){
            int[][] map=new int[2][in.readInt()];
            for(int[] part:map)for(int i=0;i<part.length;i++)part[i]=in.readInt();
            return map;
        }
    }
    void addSpecialist(OrtEnvironment env,OrtSession session,int[][] map,double alpha,long[] ids,long last) throws OrtException {
        if(alpha==0)return;
        try(OnnxTensor tokens=OnnxTensor.createTensor(env,LongBuffer.wrap(ids),new long[]{1,32});
            OnnxTensor index=OnnxTensor.createTensor(env,LongBuffer.wrap(new long[]{last}),new long[]{1})){
            Map<String,OnnxTensor> inputs=new HashMap<>();inputs.put("tokens",tokens);inputs.put("last",index);
            try(OrtSession.Result result=session.run(inputs)){
                float[] logits=((float[][])result.get(0).getValue())[0];
                double max=-Double.MAX_VALUE,sum=0;
                for(int token:map[0])max=Math.max(max,logits[token]);
                for(int token:map[0])sum+=Math.exp(logits[token]-max);
                for(int i=0;i<scores.length;i++)scores[i]*=1-alpha;
                for(int i=0;i<map[0].length;i++)scores[map[1][i]]+=alpha*Math.exp(logits[map[0][i]]-max)/sum;
            }
        }
    }
    public static void main(String[] args) throws Exception {
        String dir=args[0];
        long begin=System.nanoTime();
        Replay ranker=new Replay(dir);
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        ArrayList<String[]> probes=new ArrayList<>();
        boolean blend=args.length>1;
        int[][] map=blend?specialistMap(dir):null;
        try(BufferedReader br=new BufferedReader(new InputStreamReader(new FileInputStream(dir+(blend?"/blend-parity.tsv":"/parity.tsv")),StandardCharsets.UTF_8))){
            for(String s;(s=br.readLine())!=null;)probes.add(s.split("\t",-1));
        }
        ArrayList<Long> elapsed=new ArrayList<>(),prefixTimes=new ArrayList<>();
        int matched=0;
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);
            if(args.length>2 && "lean".equals(args[2])){
                options.setCPUArenaAllocator(false);
                options.setMemoryPatternOptimization(false);
                options.addConfigEntry("session.disable_prepacking","1");
            }
            try(OrtSession session=env.createSession(dir+"/context.onnx",options);
                OrtSession specialist=blend?env.createSession(dir+"/de33-int8.onnx",options):null){
                double init=(System.nanoTime()-begin)/1e6;
                for(int pass=0;pass<4;pass++)for(String[] probe:probes){
                    long[] history=Arrays.stream(probe[2].split(",")).mapToLong(Long::parseLong).toArray();
                    long[] tokens=blend?Arrays.stream(probe[6].split(",")).mapToLong(Long::parseLong).toArray():null;
                    int a=Integer.parseInt(probe[0]),b=Integer.parseInt(probe[1]);
                    long t=System.nanoTime();
                    try(OnnxTensor input=OnnxTensor.createTensor(env,LongBuffer.wrap(history),new long[]{1,6});
                        OrtSession.Result result=session.run(Collections.singletonMap("history",input))){
                        ranker.context(a,b,((float[][])result.get(0).getValue())[0]);
                    }
                    if(blend)ranker.addSpecialist(env,specialist,map,Double.parseDouble(probe[5]),tokens,Long.parseLong(probe[7]));
                    long startQuery=System.nanoTime();
                    String ids=ranker.query(probe[3]);
                    long end=System.nanoTime();
                    if(pass>0){elapsed.add(end-t);if(!probe[3].isEmpty())prefixTimes.add(end-startQuery);}
                    if(pass==0 && ids.equals(probe[4]))matched++;
                }
                System.out.printf(Locale.US,"{\"matches\":%d,\"cases\":%d,\"timed\":%d,\"init_ms\":%.3f,\"p50_ms\":%.3f,\"p95_ms\":%.3f,\"p99_ms\":%.3f,\"cached_prefix_p95_ms\":%.3f,\"pss_kib\":%d}%n",
                    matched,probes.size(),elapsed.size(),init,percentile(elapsed,.5),percentile(elapsed,.95),
                    percentile(elapsed,.99),percentile(prefixTimes,.95),pssKiB());
            }
        }
        if(matched!=probes.size())throw new AssertionError("Android ranking differs from host");
    }
}

