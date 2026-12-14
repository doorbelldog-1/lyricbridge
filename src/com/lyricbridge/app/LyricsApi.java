package com.lyricbridge.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

public final class LyricsApi {

    private static final int TIMEOUT_MS = 8000;
    private static final String UA = "LyricBridge/1.0 (Android)";
    private static final String BASE = "https://lrclib.net";

    private LyricsApi() {
    }

    public static String fetch(String artist, String title, long durationSec) {
        if (title == null || title.trim().isEmpty()) {
            return null;
        }
        String rawArtist = artist == null ? "" : artist.trim();
        String rawTitle = title.trim();
        String primaryArtist = extractPrimaryArtist(rawArtist);
        String cleanTitle = cleanTrackTitle(rawTitle);

        StringBuilder exact = new StringBuilder(BASE).append("/api/get?track_name=").append(enc(cleanTitle));
        if (!primaryArtist.isEmpty()) {
            exact.append("&artist_name=").append(enc(primaryArtist));
        }
        if (durationSec > 0) {
            exact.append("&duration=").append(durationSec);
        }
        String body = get(exact.toString());
        if (body != null) {
            String synced = jsonString(body, "syncedLyrics");
            if (synced != null && !synced.trim().isEmpty()) {
                return synced;
            }
        }

        if (!primaryArtist.isEmpty()) {
            String b2 = get(BASE + "/api/search?track_name=" + enc(cleanTitle)
                    + "&artist_name=" + enc(primaryArtist));
            String res2 = pickBest(b2, cleanTitle, rawArtist, durationSec, 15, false);
            if (res2 != null) {
                return res2;
            }
        }

        if (!primaryArtist.isEmpty()) {
            String b3 = get(BASE + "/api/search?q=" + enc(primaryArtist + " " + cleanTitle));
            String res3 = pickBest(b3, cleanTitle, rawArtist, durationSec, 25, false);
            if (res3 != null) {
                return res3;
            }
        }

        String b4 = get(BASE + "/api/search?q=" + enc(cleanTitle));
        String res4 = pickBest(b4, cleanTitle, rawArtist, durationSec, 15, false);
        if (res4 != null) {
            return res4;
        }

        return pickBest(b4, cleanTitle, rawArtist, durationSec, 6, true);
    }

    static String extractPrimaryArtist(String artist) {
        if (artist == null) {
            return "";
        }
        String a = artist.trim();
        int comma = a.indexOf(',');
        if (comma > 0) {
            a = a.substring(0, comma).trim();
        }
        int feat = a.toLowerCase().indexOf(" feat");
        if (feat > 0) {
            a = a.substring(0, feat).trim();
        }
        return a;
    }

    static String cleanTrackTitle(String title) {
        if (title == null) {
            return "";
        }
        String t = title.trim();
        t = t.replaceAll("(?i)\\s*[\\(\\[](feat\\.?|ft\\.?|with)\\s+[^\\)\\]]+[\\)\\]]", "");
        t = t.replaceAll("(?i)\\s+-\\s+(remaster(ed)?|explicit|clean|single|album|bonus|radio|edit|version).*$", "");
        return t.trim();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    static String get(String spec) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(spec).openConnection();
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }
            InputStream in = c.getInputStream();
            if ("gzip".equalsIgnoreCase(c.getContentEncoding())) {
                in = new GZIPInputStream(in);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            in.close();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    static List<String> searchObjectsRaw(String query) {
        List<String> out = new ArrayList<>();
        String body = get(BASE + "/api/search?q=" + enc(query == null ? "" : query.trim()));
        if (body != null) {
            out.addAll(splitObjects(body));
        }
        return out;
    }

    static List<String> searchObjects(String artist, String title) {
        List<String> out = new ArrayList<>();
        String q = (artist == null ? "" : artist) + " " + (title == null ? "" : title);
        String body = get(BASE + "/api/search?q=" + enc(q.trim()));
        if (body != null) {
            out.addAll(splitObjects(body));
        }
        if (out.isEmpty()) {
            String b2 = get(BASE + "/api/search?track_name=" + enc(title == null ? "" : title)
                    + (artist == null || artist.isEmpty() ? "" : "&artist_name=" + enc(artist)));
            if (b2 != null) {
                out.addAll(splitObjects(b2));
            }
        }
        return out;
    }

    static List<String> splitObjects(String arr) {
        List<String> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        int depth = 0;
        boolean inStr = false;
        boolean esc = false;
        int start = -1;
        for (int i = 0; i < arr.length(); i++) {
            char c = arr.charAt(i);
            if (inStr) {
                if (esc) {
                    esc = false;
                } else if (c == '\\') {
                    esc = true;
                } else if (c == '"') {
                    inStr = false;
                }
                continue;
            }
            if (c == '"') {
                inStr = true;
            } else if (c == '{') {
                if (depth == 0) {
                    start = i;
                }
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && start >= 0) {
                    out.add(arr.substring(start, i + 1));
                    start = -1;
                }
            }
        }
        return out;
    }

    static String norm(String s) {
        if (s == null) {
            return "";
        }
        String low = s.toLowerCase();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    static boolean titleMatches(String a, String b) {
        String x = norm(a);
        String y = norm(b);
        if (x.isEmpty() || y.isEmpty()) {
            return false;
        }
        if (x.equals(y)) {
            return true;
        }
        return x.length() >= 4 && y.length() >= 4 && (x.contains(y) || y.contains(x));
    }

    static boolean artistMatches(String candidateArtist, String wantArtist) {
        if (wantArtist == null || wantArtist.trim().isEmpty()) {
            return true;
        }
        if (candidateArtist == null || candidateArtist.trim().isEmpty()) {
            return false;
        }
        if (titleMatches(candidateArtist, wantArtist)) {
            return true;
        }
        for (String p : wantArtist.split(",")) {
            if (titleMatches(candidateArtist, p.trim())) {
                return true;
            }
        }
        return false;
    }

    static String pickBest(String body, String wantTitle, String wantArtist, long wantSec) {
        return pickBest(body, wantTitle, wantArtist, wantSec, 15, false);
    }

    static String pickBest(String body, String wantTitle, String wantArtist, long wantSec, long maxDiffSec, boolean allowAnyArtist) {
        List<String> objs = splitObjects(body);
        String best = null;
        long bestDiff = Long.MAX_VALUE;
        for (String o : objs) {
            String synced = jsonString(o, "syncedLyrics");
            if (synced == null || synced.trim().isEmpty()) {
                continue;
            }
            String trackName = jsonString(o, "trackName");
            String artistName = jsonString(o, "artistName");
            double dur = jsonNumber(o, "duration");

            boolean sameTitle = titleMatches(trackName, wantTitle);
            boolean sameArtist = allowAnyArtist || artistMatches(artistName, wantArtist);
            boolean durationOk = wantSec <= 0 || dur <= 0 || Math.abs(Math.round(dur) - wantSec) <= maxDiffSec;

            if (!sameTitle || !sameArtist || !durationOk) {
                continue;
            }
            if (wantSec > 0 && dur > 0) {
                long diff = Math.abs(Math.round(dur) - wantSec);
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = synced;
                }
            } else if (best == null) {
                best = synced;
            }
        }
        return best;
    }

    static double jsonNumber(String json, String key) {
        String pat = "\"" + key + "\"";
        int k = json.indexOf(pat);
        if (k < 0) {
            return -1;
        }
        int colon = json.indexOf(':', k + pat.length());
        if (colon < 0) {
            return -1;
        }
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        int j = i;
        while (j < json.length()) {
            char c = json.charAt(j);
            if ((c >= '0' && c <= '9') || c == '.' || c == '-' || c == 'e' || c == 'E' || c == '+') {
                j++;
            } else {
                break;
            }
        }
        try {
            return Double.parseDouble(json.substring(i, j));
        } catch (Exception e) {
            return -1;
        }
    }

    static String jsonString(String json, String key) {
        String pat = "\"" + key + "\"";
        int k = json.indexOf(pat);
        if (k < 0) {
            return null;
        }
        int colon = json.indexOf(':', k + pat.length());
        if (colon < 0) {
            return null;
        }
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        if (i >= json.length() || json.charAt(i) != '"') {
            return null;
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < json.length()) {
            char ch = json.charAt(i++);
            if (ch == '"') {
                return sb.toString();
            }
            if (ch == '\\' && i < json.length()) {
                char esc = json.charAt(i++);
                switch (esc) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'u':
                        if (i + 4 <= json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(json.substring(i, i + 4), 16));
                            } catch (NumberFormatException ignored) {
                                sb.append('?');
                            }
                            i += 4;
                        }
                        break;
                    default:
                        sb.append(esc);
                }
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
