// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Public GitHub metadata only. No rule, URL, package inventory or credential is an input. */
final class ReleaseCheck {
    static final String REPO = "zgat/LinkGuard";
    static final String ENDPOINT = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String RELEASES = "https://github.com/" + REPO + "/releases";
    static final int MAX_BYTES = 512 * 1024;
    private static final Pattern STABLE =
            Pattern.compile("(0|[1-9][0-9]{0,8})(\\.(0|[1-9][0-9]{0,8})){2}");

    enum State { NEWER, CURRENT, AHEAD, NO_RELEASE, INCOMPLETE, RATE_LIMIT, NETWORK, TIMEOUT, INVALID }

    static final class Result {
        final State state;
        final String version;
        Result(State state) { this(state,""); }
        Result(State state,String version) { this.state=state; this.version=version; }

        String page() {
            // Never open a URL supplied by a response, even if the release metadata changes.
            if (state==State.NEWER && STABLE.matcher(version).matches()) return RELEASES+"/tag/v"+version;
            return RELEASES;
        }
    }

    static int compare(String left,String right) {
        if (!STABLE.matcher(left).matches() || !STABLE.matcher(right).matches())
            throw new IllegalArgumentException("Expected major.minor.patch");
        String[] a=left.split("\\."), b=right.split("\\.");
        for (int i=0;i<3;i++) {
            int cmp=Integer.compare(Integer.parseInt(a[i]),Integer.parseInt(b[i]));
            if (cmp!=0) return cmp;
        }
        return 0;
    }

    static Result parse(String current,String response) {
        try {
            JSONObject json=new JSONObject(response);
            if (!Boolean.FALSE.equals(json.opt("draft")) || !Boolean.FALSE.equals(json.opt("prerelease")))
                return new Result(State.INVALID);
            String tag=json.getString("tag_name");
            if (!tag.startsWith("v")) return new Result(State.INVALID);
            String version=tag.substring(1);
            int cmp=compare(version,current);
            String expected="LinkGuard-"+version+".apk";
            JSONArray assets=json.getJSONArray("assets");
            for (int i=0;i<assets.length();i++) {
                JSONObject entry=assets.getJSONObject(i);
                if (!expected.equals(entry.opt("name")) || !"uploaded".equals(entry.opt("state"))
                        || !(entry.opt("size") instanceof Number) || entry.optLong("size",0)<=0) continue;
                return new Result(cmp>0?State.NEWER:cmp==0?State.CURRENT:State.AHEAD,version);
            }
            return new Result(State.INCOMPLETE);
        } catch (JSONException | IllegalArgumentException error) {
            return new Result(State.INVALID);
        }
    }

    static Result fetch(String current) {
        try {
            return request(current,(HttpsURLConnection)new URL(ENDPOINT).openConnection());
        } catch (IOException | RuntimeException unavailable) {
            return new Result(State.NETWORK);
        }
    }

    static Result request(String current,HttpsURLConnection connection) {
        try {
            if (!ENDPOINT.equals(connection.getURL().toExternalForm())) return new Result(State.INVALID);
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("Accept","application/vnd.github+json");
            connection.setRequestProperty("User-Agent","LinkGuard-Android");
            connection.setRequestProperty("X-GitHub-Api-Version","2026-03-10");
            long start=System.nanoTime();
            int status=connection.getResponseCode();
            if (status==404) return new Result(State.NO_RELEASE);
            if (status==403 || status==429) return new Result(State.RATE_LIMIT);
            if (status!=200) return new Result(State.NETWORK);
            if (connection.getContentLengthLong()>MAX_BYTES) return new Result(State.INVALID);
            try (InputStream in=connection.getInputStream();
                 ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[8192];
                int n;
                while ((n=in.read(buffer))!=-1) {
                    if (System.nanoTime()-start>20_000_000_000L) return new Result(State.TIMEOUT);
                    if (out.size()+n>MAX_BYTES) return new Result(State.INVALID);
                    out.write(buffer,0,n);
                }
                return parse(current,new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        } catch (SocketTimeoutException timeout) {
            return new Result(State.TIMEOUT);
        } catch (IOException | RuntimeException error) {
            return new Result(State.NETWORK);
        } finally {
            connection.disconnect();
        }
    }
}
