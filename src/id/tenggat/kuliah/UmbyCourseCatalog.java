package id.tenggat.kuliah;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class UmbyCourseCatalog {
    static final String HOST = "elearning.mercubuana-yogya.ac.id";
    private static final Pattern COURSE_CODE = Pattern.compile("[0-9]{1,20}");
    private static final Pattern RESULT_COUNT =
            Pattern.compile("(?i)\\b(?:Search results|Hasil pencarian)\\s*:\\s*([0-9]+)");
    private static final Pattern COURSE_TITLE = Pattern.compile(
            "(?is)<(?:span|div|h[1-6])\\b[^>]*\\bclass\\s*=\\s*['\"][^'\"]*\\bcoursename\\b"
                    + "[^'\"]*['\"][^>]*>\\s*<a\\b[^>]*>(.*?)</a\\s*>");

    private UmbyCourseCatalog() {}

    static boolean isCode(String value) {
        return COURSE_CODE.matcher(value).matches();
    }

    static URI searchUri(String code) {
        if (!isCode(code)) throw new IllegalArgumentException("Kode mata kuliah tidak valid.");
        return URI.create("https://" + HOST + "/course/search.php?search=" + code);
    }

    static String singleTitleMarkup(String html) {
        Matcher count = RESULT_COUNT.matcher(html);
        if (!count.find() || !"1".equals(count.group(1))) return "";
        Matcher title = COURSE_TITLE.matcher(html);
        if (!title.find()) return "";
        String markup = title.group(1).trim();
        return title.find() ? "" : markup;
    }

    static String displayName(String rawCourse, String manual, String catalogName) {
        if (!manual.isEmpty()) return manual;
        if (!catalogName.isEmpty()) return catalogName;
        return isCode(rawCourse) ? "" : rawCourse;
    }
}
