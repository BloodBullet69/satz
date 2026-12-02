package lab.keyboard;
import java.io.*;
import java.util.*;
import java.nio.LongBuffer;
import ai.onnxruntime.*;

/** Time one committed-context forward pass. Tokenization and candidate search are outside this measurement. */
public class Specialist {
    public static void main(String[] args) throws Exception {
        String dir=args[0];
        List<String> cases=new ArrayList<>();
        try(BufferedReader br=new BufferedReader(new FileReader(dir+"/de33-parity.tsv"))){
            for(String s;(s=br.readLine())!=null;)cases.add(s);
        }
        long begin=System.nanoTime();int matches=0;
        ArrayList<Long> ns=new ArrayList<>();
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);options.setInterOpNumThreads(1);
            try(OrtSession session=env.createSession(dir+"/de33-int8.onnx",options)){
                double init=(System.nanoTime()-begin)/1e6;
                for(int pass=0;pass<3;pass++)for(String line:cases){
                    String[] fields=line.split("\t");
                    long[] tokens=Arrays.stream(fields[0].split(",")).mapToLong(Long::parseLong).toArray();
                    long[] last={Long.parseLong(fields[1])};
                    long start=System.nanoTime();
                    try(OnnxTensor t=OnnxTensor.createTensor(env,LongBuffer.wrap(tokens),new long[]{1,32});
                        OnnxTensor l=OnnxTensor.createTensor(env,LongBuffer.wrap(last),new long[]{1})){
                        Map<String,OnnxTensor> inputs=new HashMap<>();inputs.put("tokens",t);inputs.put("last",l);
                        try(OrtSession.Result result=session.run(inputs)){
                            float[] logits=((float[][])result.get(0).getValue())[0];
                            int best=0;
                            for(int i=1;i<logits.length;i++)if(logits[i]>logits[best])best=i;
                            if(pass==0 && best==Integer.parseInt(fields[2]))matches++;
                        }
                    }
                    if(pass>0)ns.add(System.nanoTime()-start);
                }
                System.out.printf(Locale.US,"{\"matches\":%d,\"cases\":%d,\"timed\":%d,\"init_ms\":%.3f,\"p50_ms\":%.3f,\"p95_ms\":%.3f,\"pss_kib\":%d}%n",
                    matches,cases.size(),ns.size(),init,Replay.percentile(ns,.5),Replay.percentile(ns,.95),Replay.pssKiB());
            }
        }
    }
}

