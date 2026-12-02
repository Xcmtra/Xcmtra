package eu.kanade.tachiyomi.extension.ar.unimanga;

import eu.kanade.tachiyomi.source.model.FilterList;
import eu.kanade.tachiyomi.source.model.MangasPage;
import eu.kanade.tachiyomi.source.model.Page;
import eu.kanade.tachiyomi.source.model.SChapter;
import eu.kanade.tachiyomi.source.model.SManga;
import eu.kanade.tachiyomi.source.model.SMangaUpdate;
import eu.kanade.tachiyomi.source.online.HttpSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import kotlin.coroutines.Continuation;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

public final class UniManga extends HttpSource {
    private static final String HOME = "https://unimanga.net";
    private static final long SOURCE_ID = 471204591584820041L;
    private static final int CHAPTER_BATCH = 200;
    private static final Pattern TITLE = Pattern.compile("/titles/[^/]+");
    private static final Pattern CHAPTER = Pattern.compile("/titles/[^/]+/chapter/[0-9]+(?:\\.[0-9]+)?");

    @Override public String getName() { return "UniManga"; }
    @Override public String getBaseUrl() { return HOME; }
    @Override public String getLang() { return "ar"; }
    @Override public long getId() { return SOURCE_ID; }
    @Override public boolean getSupportsLatest() { return true; }
    @Override public FilterList getFilterList() { return new FilterList(List.of()); }
    @Override public String getMangaUrl(SManga manga) { return HOME + manga.getUrl(); }
    @Override public String getChapterUrl(SChapter chapter) { return HOME + chapter.getUrl(); }

    @Override
    public Object getPopularManga(int page, Continuation<? super MangasPage> result) {
        return catalog(HttpUrl.get(HOME + "/titles").newBuilder()
            .addQueryParameter("sort", "views").addQueryParameter("page", Integer.toString(page)).build());
    }

    @Override
    public Object getLatestUpdates(int page, Continuation<? super MangasPage> result) {
        return catalog(HttpUrl.get(HOME + "/titles").newBuilder()
            .addQueryParameter("page", Integer.toString(page)).build());
    }

    @Override
    public Object getSearchManga(int page, String query, FilterList filters, Continuation<? super MangasPage> result) {
        if (query.isBlank()) return getLatestUpdates(page, result);
        return catalog(HttpUrl.get(HOME + "/search").newBuilder()
            .addQueryParameter("q", query.trim()).addQueryParameter("page", Integer.toString(page)).build());
    }

    private MangasPage catalog(HttpUrl url) {
        Document document = fetch(url.toString(), false);
        List<SManga> titles = new ArrayList<>();
        for (Element card : document.select("a.um-card[href]")) {
            String path = sitePath(card.absUrl("href"), TITLE);
            Element title = card.selectFirst("strong");
            if (path == null || title == null || title.text().isEmpty()) continue;
            SManga manga = SManga.Companion.create();
            manga.setUrl(path);
            manga.setTitle(title.text());
            Element cover = card.selectFirst("img[src]");
            if (cover != null) manga.setThumbnail_url(cover.absUrl("src"));
            titles.add(manga);
        }
        return new MangasPage(titles, !titles.isEmpty() && document.selectFirst("a[rel=next]") != null);
    }

    @Override
    public Object getMangaUpdate(SManga manga, List<? extends SChapter> existingChapters,
                                 boolean fetchDetails, boolean fetchChapters,
                                 Continuation<? super SMangaUpdate> result) {
        if (!fetchDetails && !fetchChapters) return new SMangaUpdate(manga, new ArrayList<>(existingChapters));

        String url = getMangaUrl(manga);
        Document document = fetch(url, false);
        SManga details = manga;
        if (fetchDetails) {
            Element heading = document.selectFirst("main h1");
            if (heading == null) throw new IllegalStateException("تعذر قراءة بيانات العنوان من UniManga");
            details = SManga.Companion.create();
            details.setUrl(manga.getUrl());
            details.setTitle(heading.text());
            details.setDescription(document.select("meta[name=description]").attr("content"));
            details.setThumbnail_url(document.select("meta[property=og:image]").attr("content"));
        }

        if (!fetchChapters) return new SMangaUpdate(details, new ArrayList<>(existingChapters));
        Map<String, SChapter> chapters = new LinkedHashMap<>();
        int offset = readChapterRows(document, manga.getUrl(), chapters);
        if (offset == 0) throw new IllegalStateException("تعذر قراءة قائمة الفصول من UniManga");

        while (true) {
            String next = url + "/chapter-rows?offset=" + offset + "&limit=" + CHAPTER_BATCH;
            int previousSize = chapters.size();
            int rows = readChapterRows(fetch(next, true), manga.getUrl(), chapters);
            if (rows == 0) break;
            if (chapters.size() == previousSize) {
                throw new IllegalStateException("كرر UniManga صفحة الفصول");
            }
            offset += rows;
            if (rows < CHAPTER_BATCH) break;
        }

        return new SMangaUpdate(details, new ArrayList<>(chapters.values()));
    }

    private int readChapterRows(Document document, String titlePath, Map<String, SChapter> chapters) {
        int rows = 0;
        for (Element link : document.select("li.tp-row a[href*=/chapter/]")) {
            String path = sitePath(link.absUrl("href"), CHAPTER);
            if (path == null || !path.startsWith(titlePath + "/chapter/")) continue;
            rows++;
            if (chapters.containsKey(path)) continue;
            String number = path.substring(path.lastIndexOf('/') + 1);
            Element subtitle = link.selectFirst("bdi");
            SChapter chapter = SChapter.Companion.create();
            chapter.setUrl(path);
            chapter.setChapter_number(Float.parseFloat(number));
            chapter.setName("الفصل " + number + (subtitle == null ? "" : " — " + subtitle.text()));
            chapters.put(path, chapter);
        }
        return rows;
    }

    @Override
    public Object getPageList(SChapter chapter, Continuation<? super List<Page>> result) {
        String url = getChapterUrl(chapter);
        Document document = fetch(url, false);
        List<Page> pages = new ArrayList<>();
        for (Element image : document.select(".rd-page img[src]")) {
            String imageUrl = image.absUrl("src");
            if (imageUrl.startsWith("https://cdn.unimanga.net/chapters/")) {
                pages.add(new Page(pages.size(), url, imageUrl, null));
            }
        }
        if (pages.isEmpty()) throw new IllegalStateException("لم تظهر صفحات هذا الفصل في UniManga");
        return pages;
    }

    @Override
    protected Request imageRequest(Page page) {
        return new Request.Builder().url(page.getImageUrl()).headers(getHeaders())
            .header("Referer", page.getUrl()).build();
    }

    private Document fetch(String url, boolean fragment) {
        Request.Builder request = new Request.Builder().url(url).headers(getHeaders());
        if (fragment) {
            request.header("Accept", "text/html");
            request.header("X-Requested-With", "XMLHttpRequest");
        }

        try (Response response = getClient().newCall(request.build()).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) {
                throw new IllegalStateException("تعذر تحميل UniManga (HTTP " + response.code() + ")");
            }
            return Jsoup.parse(body.string(), response.request().url().toString());
        } catch (java.io.IOException error) {
            throw new IllegalStateException("تعذر الاتصال بموقع UniManga", error);
        }
    }

    private static String sitePath(String address, Pattern pattern) {
        HttpUrl url = HttpUrl.parse(address);
        if (url == null || !url.isHttps() || !url.host().equals("unimanga.net")) return null;
        String path = url.encodedPath();
        return pattern.matcher(path).matches() ? path : null;
    }
}
