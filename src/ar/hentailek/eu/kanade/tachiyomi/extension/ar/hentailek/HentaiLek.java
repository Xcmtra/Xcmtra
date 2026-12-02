package eu.kanade.tachiyomi.extension.ar.hentailek;

import eu.kanade.tachiyomi.source.model.*;
import eu.kanade.tachiyomi.source.online.HttpSource;
import java.io.IOException;
import java.util.*;
import kotlin.coroutines.Continuation;
import okhttp3.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

public final class HentaiLek extends HttpSource {
    private static final String HOME = "https://hentailek.com";

    @Override public String getName() { return "هنتاي ليك"; }
    @Override public String getBaseUrl() { return HOME; }
    @Override public String getLang() { return "ar"; }
    @Override public long getId() { return 1258840903039841012L; }
    @Override public boolean getSupportsLatest() { return true; }
    @Override public FilterList getFilterList() { return new FilterList(List.of()); }
    @Override public String getMangaUrl(SManga manga) { return HOME + manga.getUrl(); }
    @Override public String getChapterUrl(SChapter chapter) { return HOME + chapter.getUrl(); }

    @Override
    public Object getPopularManga(int page, Continuation<? super MangasPage> result) {
        return browse("/library", "sort", "popular", page);
    }

    @Override
    public Object getLatestUpdates(int page, Continuation<? super MangasPage> result) {
        return browse("/library", "sort", "latest", page);
    }

    @Override
    public Object getSearchManga(int page, String query, FilterList filters, Continuation<? super MangasPage> result) {
        return query.isBlank() ? getLatestUpdates(page, result) : browse("/search", "q", query.trim(), page);
    }

    private MangasPage browse(String path, String parameter, String value, int page) {
        HttpUrl url = HttpUrl.get(HOME + path).newBuilder()
            .addQueryParameter(parameter, value).addQueryParameter("page", Integer.toString(page)).build();
        Document document = fetch(url.toString());
        Map<String, SManga> results = new LinkedHashMap<>();
        for (Element link : document.select("a:has(h3)[href]")) {
            String mangaPath = pathOf(link, "/manga/[^/]+");
            if (mangaPath == null || results.containsKey(mangaPath)) continue;
            SManga manga = SManga.Companion.create();
            manga.setUrl(mangaPath);
            manga.setTitle(link.select("h3").first().text());
            Element cover = link.selectFirst("img[src]");
            if (cover != null) manga.setThumbnail_url(cover.absUrl("src"));
            results.put(mangaPath, manga);
        }
        return new MangasPage(new ArrayList<>(results.values()), document.selectFirst("a[rel=next]") != null);
    }

    @Override
    public Object getMangaUpdate(SManga manga, List<? extends SChapter> existing,
                                  boolean fetchDetails, boolean fetchChapters,
                                  Continuation<? super SMangaUpdate> result) {
        if (!fetchDetails && !fetchChapters) return new SMangaUpdate(manga, new ArrayList<>(existing));
        Document document = fetch(getMangaUrl(manga));
        if (fetchDetails) {
            Element heading = document.selectFirst("h1.h-hero");
            if (heading == null) throw new IllegalStateException("تعذر قراءة بيانات العنوان");
            manga.setTitle(heading.text());
            Element cover = document.selectFirst("img[src*=cover]");
            if (cover != null) manga.setThumbnail_url(cover.absUrl("src"));
            Element summaryHeading = document.selectFirst("h3.h-sub:contains(الملخّص)");
            if (summaryHeading != null && summaryHeading.nextElementSibling() != null) {
                manga.setDescription(summaryHeading.nextElementSibling().text());
            }
            manga.setInitialized(true);
        }
        if (!fetchChapters) return new SMangaUpdate(manga, new ArrayList<>(existing));
        Map<String, SChapter> chapters = new LinkedHashMap<>();
        for (Element link : document.select("div.overflow-hidden a[href]")) {
            String path = pathOf(link, "/manga/[^/]+/chapter-[^/]+");
            if (path == null || !path.startsWith(manga.getUrl() + "/") || chapters.containsKey(path)) continue;
            SChapter chapter = SChapter.Companion.create();
            chapter.setUrl(path);
            Element name = link.selectFirst("span.min-w-0");
            chapter.setName(name == null ? link.text() : name.text());
            chapters.put(path, chapter);
        }
        return new SMangaUpdate(manga, new ArrayList<>(chapters.values()));
    }

    @Override
    public Object getPageList(SChapter chapter, Continuation<? super List<Page>> result) {
        String url = getChapterUrl(chapter);
        List<Page> pages = new ArrayList<>();
        for (Element image : fetch(url).select("div.reader-page img[src]")) {
            String address = image.absUrl("src");
            if (address.startsWith("https://")) pages.add(new Page(pages.size(), url, address, null));
        }
        if (pages.isEmpty()) throw new IllegalStateException("لم تظهر صفحات الفصل");
        return pages;
    }

    @Override
    protected Request imageRequest(Page page) {
        return new Request.Builder().url(page.getImageUrl()).headers(getHeaders())
            .header("Referer", page.getUrl()).build();
    }

    private static String pathOf(Element link, String pattern) {
        HttpUrl url = HttpUrl.parse(link.absUrl("href"));
        if (url == null || !url.isHttps() || !url.host().equals("hentailek.com")) return null;
        String path = url.encodedPath();
        return path.matches(pattern) ? path : null;
    }

    private Document fetch(String url) {
        Request request = new Request.Builder().url(url).headers(getHeaders()).build();
        try (Response response = getClient().newCall(request).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) {
                throw new IllegalStateException("رفض موقع المصدر الطلب (HTTP " + response.code() + ")");
            }
            return Jsoup.parse(body.string(), response.request().url().toString());
        } catch (IOException error) {
            throw new IllegalStateException("تعذر الاتصال بموقع المصدر", error);
        }
    }
}
