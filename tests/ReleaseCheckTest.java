// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import static local.linkguard.app.ReleaseCheck.State;

public final class ReleaseCheckTest {
    private static int checks;
    private static void ok(boolean value) {
        if (!value)throw new AssertionError("release check "+(checks+1));
        checks++;
    }
    private static String sample(String version) {
        return "{\"draft\":false,\"prerelease\":false,\"tag_name\":\"v"+version+"\","
                +"\"html_url\":\"https://invalid.example/download\","
                +"\"assets\":[{\"name\":\"SHA256SUMS\"},{\"name\":\"LinkGuard-"+version+".apk\","
                +"\"size\":10000,\"state\":\"uploaded\",\"browser_download_url\":\"https://invalid.example/\"}]}";
    }

    private static final class Mock extends HttpsURLConnection {
        private final int code;
        private final byte[] bytes;
        long declared=-1;
        boolean closed;
        Mock(String endpoint,int code,String body) throws Exception {
            super(new URL(endpoint));
            this.code=code;
            bytes=body.getBytes(StandardCharsets.UTF_8);
        }
        public void connect(){}
        public void disconnect(){closed=true;}
        public boolean usingProxy(){return false;}
        public String getCipherSuite(){return null;}
        public Certificate[] getLocalCertificates(){return null;}
        public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode() throws IOException {
            if(code==-1)throw new IOException();
            if(code==-2)throw new SocketTimeoutException();
            return code;
        }
        public long getContentLengthLong(){return declared;}
        public InputStream getInputStream(){return new ByteArrayInputStream(bytes);}
    }

    public static void main(String[] args) throws Exception {
        String now="1.0.3",sample=sample("1.0.10");
        ok(ReleaseCheck.compare("1.0.10","1.0.9")>0);
        ok(ReleaseCheck.compare("1.11.0","1.2.99")>0);
        ok(ReleaseCheck.compare("10.0.0","2.9.9")>0);
        ok(ReleaseCheck.parse(now,sample(now)).state==State.CURRENT);
        ok(ReleaseCheck.parse(now,sample("1.0.2")).state==State.AHEAD);
        ReleaseCheck.Result update=ReleaseCheck.parse(now,sample);
        ok(update.state==State.NEWER && update.version.equals("1.0.10"));
        ok(update.page().equals(ReleaseCheck.RELEASES+"/tag/v1.0.10"));
        for(String invalid:List.of("", "1.0", "1.0.10-beta", "1.0.10+preview", "1.00.3", ".0.1",
                "0001.3.4","9999999999.2.3","1.0.2/path","1.0.8?token=bad","1.0.3#x"," 1.2.3","1.2.3 ")) {
            ok(ReleaseCheck.parse(now,sample(invalid)).state==State.INVALID);
        }
        for(String body:List.of("","{}","[]","not JSON","null",sample.replace("false","true"),
                sample.replace("\"draft\":false","\"draft\":true"),sample.replace("\"prerelease\":false","\"prerelease\":true"),
                sample.replace("\"draft\":false,",""),sample.replace("v1.0.10","1.0.10"))) {
            ok(ReleaseCheck.parse(now,body).state==State.INVALID);
        }
        for(String incomplete:List.of(sample.replace(".apk",".aab"),sample.replace("uploaded","starter"),
                sample.replace("10000","0"),sample.replace("LinkGuard-","Other-"),sample.replace("10000","\"10000\""))) {
            ok(ReleaseCheck.parse(now,incomplete).state==State.INCOMPLETE);
        }
        Mock request=new Mock(ReleaseCheck.ENDPOINT,200,sample);
        ok(ReleaseCheck.request(now,request).state==State.NEWER);
        ok(request.closed && !request.getInstanceFollowRedirects() && request.getRequestMethod().equals("GET"));
        ok(!request.getDoOutput() && request.getConnectTimeout()>0 && request.getReadTimeout()>0);
        ok(request.getURL().getQuery()==null && request.getRequestProperties().size()==3);
        ok("LinkGuard-Android".equals(request.getRequestProperty("User-Agent")));
        ok(request.getRequestProperty("Authorization")==null && request.getRequestProperty("Cookie")==null);
        for(int code:new int[]{404,403,429,500,301,302,-1,-2}) {
            Mock response=new Mock(ReleaseCheck.ENDPOINT,code,sample);
            State expected=code==404?State.NO_RELEASE:code==403||code==429?State.RATE_LIMIT:
                    code==-2?State.TIMEOUT:State.NETWORK;
            ok(ReleaseCheck.request(now,response).state==expected && response.closed);
        }
        Mock large=new Mock(ReleaseCheck.ENDPOINT,200,sample);
        large.declared=ReleaseCheck.MAX_BYTES+1;
        ok(ReleaseCheck.request(now,large).state==State.INVALID);
        Mock chunked=new Mock(ReleaseCheck.ENDPOINT,200," ".repeat(ReleaseCheck.MAX_BYTES)+sample);
        ok(ReleaseCheck.request(now,chunked).state==State.INVALID);
        Mock other=new Mock("https://invalid.example/",200,sample);
        ok(ReleaseCheck.request(now,other).state==State.INVALID && other.closed);
        System.out.println("PASS "+checks+" release parser, version and transport checks");
        if (args.length==2 && args[0].equals("--live")) {
            ReleaseCheck.Result latest=ReleaseCheck.fetch("1.0.3");
            if (latest.state!=State.NEWER)throw new AssertionError("GitHub latest: "+latest.state);
            ReleaseCheck.Result installed=ReleaseCheck.fetch(args[1]);
            if (!installed.version.equals(latest.version))throw new AssertionError("GitHub version changed during check");
            System.out.println("Live GitHub stable version "+latest.version+" "+latest.page());
            System.out.println("1.0.3 -> "+latest.state+", "+args[1]+" -> "+installed.state);
        }
    }
}
