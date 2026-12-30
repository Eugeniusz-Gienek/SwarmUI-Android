package io.github.eugeniusz_gienek.swarmui.swarm;

import java.net.URLDecoder;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A link to a model, as somebody copies it from a browser, and what SwarmUI needs to download it. */
public final class Source {
    public enum Kind {
        /** Can be downloaded just like that. */
        FILE,
        /** A page or a file on CivitAI, which knows more about it. */
        CIVITAI,
        /** A page on Hugging Face, but it isn't said which of the files. */
        REPO,
        /** A page on CivitAI that isn't a model. */
        OTHER_PAGE,
        /** An old format that can have malware in it. SwarmUI doesn't download those. */
        PICKLE,
        /** No link at all. */
        NOTHING
    }

    /** What SwarmUI itself asks for. It sends this on to civitai.red, and older ones only know this. */
    public static final String CIVITAI = "https://civitai.com/", HUGGING_FACE = "https://huggingface.co/";
    private static final Pattern LINK = Pattern.compile("https?://[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLACE = Pattern.compile("https?://(?:www\\.)?([^/?#]+)/?([^?#]*)(\\?[^#]*)?(?:#.*)?", Pattern.CASE_INSENSITIVE);
    private static final List<String> SAFE = Arrays.asList(".safetensors", ".sft", ".gguf"), PICKLES = Arrays.asList(".ckpt", ".pth", ".pt", ".bin");

    public final Kind kind;
    /** What to download, or the page to look at. */
    public final String url;
    /** A name for the file, without the ending. */
    public final String name;
    /** CivitAI's numbers, or null. */
    public final String model, version;

    private Source(Kind kind, String url, String name, String model, String version) {
        this.kind = kind;
        this.url = url;
        this.name = name;
        this.model = model;
        this.version = version;
    }

    private static Source of(Kind kind, String url, String name) {
        return new Source(kind, url, name, null, null);
    }

    /** Finds the first link in a text. Apps like to share a title together with it. */
    public static Source read(String text) {
        Matcher link = LINK.matcher(text == null ? "" : text);
        if (!link.find()) return of(Kind.NOTHING, "", "");
        String url = link.group();
        Matcher parts = PLACE.matcher(url);
        if (!parts.matches()) return of(Kind.NOTHING, "", "");
        String host = parts.group(1).toLowerCase(Locale.ROOT), path = parts.group(2), query = parts.group(3) == null ? "" : parts.group(3);
        String[] steps = path.split("/");
        if (host.equals("civitai.com") || host.equals("civitai.red") || host.equals("civitai.green")) return civitai(url, steps, query);
        if (host.equals("huggingface.co") || host.equals("hf.co")) return huggingFace(url, steps);
        String last = steps[steps.length - 1];
        if (ends(last, PICKLES)) return of(Kind.PICKLE, url, "");
        return of(Kind.FILE, url, clean(decoded(last)));
    }

    /** Whether it's worth to ask for a download when another app sends this text. */
    public static boolean model(String text) {
        Source source = read(text);
        if (source.kind == Kind.CIVITAI || source.kind == Kind.REPO) return true;
        return source.kind == Kind.FILE && (source.url.startsWith(HUGGING_FACE) || ends(source.url.replaceAll("[?#].*$", ""), SAFE));
    }

    private static Source civitai(String url, String[] steps, String query) {
        String version = null;
        Matcher asked = Pattern.compile("[?&]modelVersionId=(\\d+)", Pattern.CASE_INSENSITIVE).matcher(query);
        if (asked.find()) version = asked.group(1);
        if (steps.length >= 2 && steps[0].equals("models") && steps[1].matches("\\d+")) return new Source(Kind.CIVITAI, url, "", steps[1], version);
        boolean download = steps.length >= 4 && steps[0].equals("api") && steps[1].equals("download") && steps[2].equals("models");
        boolean about = steps.length >= 4 && steps[0].equals("api") && steps[1].equals("v1") && steps[2].equals("model-versions");
        if ((download || about) && steps[3].matches("\\d+")) return new Source(Kind.CIVITAI, url, "", null, steps[3]);
        return of(Kind.OTHER_PAGE, url, "");
    }

    /** org/repo/blob/main/folder/file.safetensors is the page, and with "resolve" it's the file. */
    private static Source huggingFace(String url, String[] steps) {
        if (steps.length < 2) return of(Kind.REPO, HUGGING_FACE + "models", "");
        String repo = HUGGING_FACE + steps[0] + "/" + steps[1];
        if (steps.length < 5 || !steps[2].equals("blob") && !steps[2].equals("resolve")) return of(Kind.REPO, repo + "/tree/main", "");
        String file = String.join("/", Arrays.copyOfRange(steps, 4, steps.length));
        if (ends(file, PICKLES)) return of(Kind.PICKLE, url, "");
        if (!ends(file, SAFE)) return of(Kind.REPO, repo + "/tree/" + steps[3], "");
        return of(Kind.FILE, repo + "/resolve/" + steps[3] + "/" + file, clean(decoded(steps[steps.length - 1])));
    }

    static boolean safe(String file) {
        return ends(file, SAFE);
    }

    private static boolean ends(String file, List<String> with) {
        String low = file.toLowerCase(Locale.ROOT);
        for (String one : with) if (low.endsWith(one)) return true;
        return false;
    }

    private static String decoded(String text) {
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            return text;
        }
    }

    /** A name for a file: without the ending, and without what SwarmUI would change anyway. */
    public static String clean(String name) {
        String clean = name.trim();
        for (String end : SAFE) if (clean.toLowerCase(Locale.ROOT).endsWith(end)) clean = clean.substring(0, clean.length() - end.length());
        // SwarmUI simply leaves out dots, and then v1.5 would be v15 there
        return clean.replaceAll("[|\\\\/:*?\"<>,&!\\[\\]()#%~@;$^.]", "-").replaceAll("\\s+", "_");
    }

    /** CivitAI has moved its downloads around. This is the address that every SwarmUI adds the user's key to. */
    static String home(String url) {
        return url.replaceFirst("^https?://(?:www\\.)?civitai\\.(?:com|red|green)/", CIVITAI);
    }
}
