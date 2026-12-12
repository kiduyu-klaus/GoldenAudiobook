package com.example.goldenaudiobook.data;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.model.Category;
import com.example.goldenaudiobook.model.NavItem;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Data source for scraping content from goldenaudiobooks.com using JSoup
 */
public class WebDataSource {
    private static final String TAG = "WebDataSource";
    private static final String BASE_URL = "https://goldenaudiobooks.com/";
    private static final String CATEGORY_INDEX_URL = BASE_URL + "category/";
    private static final int TIMEOUT = 30000;

    // Pagination state
    private int currentPage = 1;
    private int totalPages = 1;
    private String nextPageUrl = null;
    private String previousPageUrl = null;

    private final ExecutorService executor;
    private final Handler mainHandler;
    // Accessed only by executor tasks, which run serially on this data source.
    private String cachedFirstPageQuery;
    private String cachedFirstPageNextUrl;
    private boolean hasCachedFirstPageNextUrl;

    public WebDataSource() {
        this.executor = Executors.newSingleThreadExecutor();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    /**
     * Callback interface for async operations
     */
    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception e);
    }

    /**
     * Fetch random audiobooks for home page
     */
    public void getRandomAudiobooks(Callback<List<Audiobook>> callback) {
        getRandomAudiobooksPage(BASE_URL, callback);
    }

    /**
     * Fetch random audiobooks with pagination
     */
    public void getRandomAudiobooksPage(String url, Callback<List<Audiobook>> callback) {
        executor.execute(() -> {
            try {
                List<Audiobook> audiobooks = new ArrayList<>();
                String newurl=url;


                if(!newurl.contains("https")){ // Check if URL is absolute
                    newurl = BASE_URL+"?_page="+(currentPage+1);
                    Log.i(TAG, "getRandomAudiobooksPage: next "+newurl);
                    currentPage++; //
                }else{
                    if(currentPage>1){
                        currentPage--;
                    }
                }

                Document doc = Jsoup.connect(newurl)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                // Parse pagination info
                parseRandomPagination(doc);

                // Parse posts - try multiple selectors
                Elements posts = doc.select("div.pt-cv-content-item");

                if (posts.isEmpty()) {
                    posts = doc.select("li.arpw-li.arpw-clearfix");
                }

                Log.i(TAG, "getRandomAudiobooks: " + posts.size());

                for (Element post : posts) {
                    Audiobook audiobook = parseAudiobookFromPost(post, "random");
                    if (audiobook != null && audiobook.getTitle() != null) {
                        audiobooks.add(audiobook);
                    }
                }

                // If no posts found from archive, try alternate selectors
                if (audiobooks.isEmpty()) {
                    audiobooks = parseFromAlternateSelectors(doc);
                }

                List<Audiobook> finalAudiobooks = audiobooks;
                mainHandler.post(() -> callback.onSuccess(finalAudiobooks));
            } catch (IOException e) {
                Log.e(TAG, "Error fetching random audiobooks", e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Parse pagination info from random/home page
     */
    private void parseRandomPagination(Document doc) {
        nextPageUrl = null;
        previousPageUrl = null;
        try {
            // Parse total pages from pagination element
            Element paginationElement = doc.selectFirst(".pt-cv-pagination.pt-cv-ajax.pagination");
            if (paginationElement != null) {
                String totalPagesStr = paginationElement.attr("data-totalpages");
                try {
                    totalPages = Integer.parseInt(totalPagesStr);
                } catch (NumberFormatException e) {
                    totalPages = 1;
                }

                Element currentPageElement =
                        paginationElement.selectFirst("li.cv-pageitem-number.active a, li.active a");

                if (currentPageElement != null) {
                    currentPage = Integer.parseInt(currentPageElement.text().trim());
                } else {
                    String currentPageAttr = paginationElement.attr("data-currentpage");
                    try {
                        if (!currentPageAttr.isEmpty()) {
                            currentPage = Integer.parseInt(currentPageAttr);
                        }
                    } catch (NumberFormatException e) {
                        Log.w(TAG, "Could not parse data-currentpage: " + currentPageAttr);
                    }
                }

                Log.i(TAG, "Current page: " + currentPage);

                // Find next page URL
                Element nextLink = paginationElement.selectFirst(".cv-pageitem-last a, .pt-cv-pageitem-last a");
                if (nextLink != null) {
                    Log.i(TAG, "next: "+nextLink);
                    nextPageUrl = nextLink.attr("href");
                } else {
                    // Try next page link

                    String nextPageUrl1 = BASE_URL+"?_page="+(currentPage+1);
                    if (currentPage < totalPages) {
                        Log.i(TAG, "next: "+nextPageUrl);
                        this.nextPageUrl = nextPageUrl1;
                        nextPageUrl = nextPageUrl1;
                    }
                    //this.


                }

                // Find previous page URL
                Element prevLink = paginationElement.selectFirst(".cv-pageitem-first a, .pt-cv-pageitem-first a");
                if (prevLink != null) {
                    previousPageUrl = prevLink.attr("href");
                } else {
                    // For first page, previous URL should be same base
                    if (currentPage == 1) {
                        previousPageUrl = BASE_URL;
                    }else{
                        previousPageUrl = BASE_URL+"?_page="+(currentPage-1);
                    }
                }

                Log.d(TAG, "Pagination: page " + currentPage + " of " + totalPages);
                Log.d(TAG, "current page URL: " + nextPageUrl);
                Log.d(TAG, "Next page URL: " + nextPageUrl);
                Log.d(TAG, "Previous page URL: " + previousPageUrl);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing pagination", e);
        }
    }

    /**
     * Get current page number
     */
    public int getCurrentPage() {
        return currentPage;
    }

    /**
     * Get total pages
     */
    public int getTotalPages() {
        return totalPages;
    }

    /**
     * Check if next page exists
     */
    public boolean hasNextPage() {
        return nextPageUrl != null && currentPage < totalPages;
    }

    /**
     * Check if previous page exists
     */
    public boolean hasPreviousPage() {
        return currentPage > 1;
    }

    /**
     * Get URL for next page
     */
    public String getNextPageUrl() {
        return nextPageUrl;
    }

    /**
     * Get URL for previous page
     */
    public String getPreviousPageUrl() {
        if (previousPageUrl != null) {
            return previousPageUrl;
        }
        // Construct previous page URL if not found
        if (currentPage > 1) {
            if (currentPage == 2) {
                return BASE_URL;
            }
            return BASE_URL + "page/" + (currentPage - 1) + "/";
        }
        return null;
    }
    /**
     * Fetch audiobooks by category with pagination
     */
    public void getAudiobooksByCategory(String categoryUrl, Callback<List<Audiobook>> callback) {
        getAudiobooksByCategoryPage(categoryUrl, null, callback);
    }

    /**
     * Fetch audiobooks by category with specific page URL
     */
    public void getAudiobooksByCategoryPage(String categoryUrl, String pageUrl, Callback<List<Audiobook>> callback) {
        executor.execute(() -> {
            try {
                this.nextPageUrl = null;
                List<Audiobook> audiobooks = new ArrayList<>();
                String url = pageUrl != null ? pageUrl : categoryUrl;

                Document doc = Jsoup.connect(url)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                // Parse pagination info
                String nextPageUrl = parseCategoryPagination(doc);

                // Updated selectors based on the HTML structure
                Elements posts = doc.select("article[id^=post-]");
                if (posts.isEmpty()) {
                    posts = doc.select("li.ilovewp-post");
                }
                if (posts.isEmpty()) {
                    posts = doc.select("article.post");
                }
                Log.i(TAG, "getAudiobooksByCategory: "+ posts.size());
                for (Element post : posts) {
                    Audiobook audiobook = parseAudiobookFromPost(post, "category");
                    if (audiobook != null && audiobook.getTitle() != null) {
                        audiobooks.add(audiobook);
                    }
                }

                // Store the next page URL for this category
                this.nextPageUrl = nextPageUrl;

                mainHandler.post(() -> callback.onSuccess(audiobooks));
            } catch (IOException e) {
                Log.e(TAG, "Error fetching category audiobooks", e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Parse pagination info from category page
     * Returns the URL for the next page (Older Posts)
     */
    private String parseCategoryPagination(Document doc) {
        try {
            // Look for nav-previous link (Older Posts)
            Element navPrevious = doc.selectFirst(".nav-previous a, .nav-previous");
            if (navPrevious != null) {
                Element link = navPrevious.selectFirst("a[href]");
                if (link != null) {
                    String href = link.attr("href");
                    Log.d(TAG, "Found next page URL: " + href);
                    return href;
                }
            }

            // Also check for nav-links with older posts
            Element olderPosts = doc.selectFirst(".nav-links a[rel=prev], .nav-links .nav-previous a");
            if (olderPosts != null) {
                String href = olderPosts.attr("href");
                Log.d(TAG, "Found older posts URL: " + href);
                return href;
            }

            // Try to find any pagination link that contains "page" in URL
            Elements pageLinks = doc.select("a[href*='/page/']");
            for (Element link : pageLinks) {
                String href = link.attr("href");
                if (href.contains("/page/") ) {
                    // Extract page number
                    java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("/page/(\\d+)/");
                    java.util.regex.Matcher matcher = pattern.matcher(href);
                    if (matcher.find()) {
                        int pageNum = Integer.parseInt(matcher.group(1));
                        // Return the first page link found (assuming ascending order)
                        if (pageNum > 1) {
                            Log.d(TAG, "Found page link: " + href);
                            return href;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing category pagination", e);
        }
        return null;
    }

    /**
     * Get the next page URL for categories
     */
    public String getCategoryNextPageUrl() {
        return nextPageUrl;
    }

    /**
     * Parse audiobook from post element based on audiobookcard.txt structure
     */


    /**
     * Fetch all audiobooks by an author
     */
    public void getAuthorAllResultsAudiobooks(String authorUrl, Callback<List<Audiobook>> callback) {
        executor.execute(() -> {
            try {
                List<Audiobook> audiobooks = new ArrayList<>();

                Document doc = Jsoup.connect(authorUrl)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                // Parse posts from author page - use the structure from author pages
                Elements posts = doc.select("li.ilovewp-post");
                if (posts.isEmpty()) {
                    posts = doc.select("article[id^=post-]");
                }
                if (posts.isEmpty()) {
                    posts = doc.select("article.post");
                }

                Log.i(TAG, "getAuthorAllResultsAudiobooks: Found " + posts.size() + " posts for author URL: " + authorUrl);

                for (Element post : posts) {
                    Audiobook audiobook = parseAudiobookFromPost(post, "author");
                    if (audiobook != null && audiobook.getTitle() != null && !audiobook.getTitle().isEmpty()) {
                        audiobooks.add(audiobook);
                    }
                }

                List<Audiobook> finalAudiobooks = audiobooks;
                mainHandler.post(() -> callback.onSuccess(finalAudiobooks));
            } catch (IOException e) {
                Log.e(TAG, "Error fetching author audiobooks: " + authorUrl, e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Parse audiobook from author page posts
     * Based on the author page HTML structure
     */
    private void parseAuthorBooksPost(Element post, Audiobook audiobook) {
        try {
            // Parse title from h2.title-post a (same as category structure)
            Element titleElement = post.selectFirst("h2.title-post a");
            if (titleElement == null) {
                titleElement = post.selectFirst(".entry-title a, .post-title a, h2 a");
            }

            if (titleElement != null) {
                String rawTitle = titleElement.text().trim();
                int dashIndex = rawTitle.indexOf('–');
                String title = rawTitle;
                String author = "";
                if (dashIndex > 0) {
                    author = rawTitle.substring(0, dashIndex).trim();
                    title = rawTitle.substring(dashIndex + 1).trim();
                }

                audiobook.setTitle(title.replace("Audiobook","").trim());
                String url = titleElement.attr("href");
                audiobook.setUrl(url);
                if (!author.isEmpty()) {
                    audiobook.setAuthor(author);
                }
                Log.d(TAG, "Author page result title: " + title);
            }

            // Parse image from .post-cover img or img attachment
            Element imgElement = post.selectFirst("img");
            if (imgElement != null) {
                String imageUrl = getCardImageUrl(imgElement);
                audiobook.setImageUrl(removeDimensions(imageUrl));
                Log.d(TAG, "Author page result image: " + imageUrl);
            }

            // Parse categories from .post-meta-category a
            Elements categoryElements = post.select(".post-meta-category a[rel=category tag]");
            if (!categoryElements.isEmpty()) {
                for (Element cat : categoryElements) {
                    audiobook.addCategory(cat.text());
                }
            } else {
                audiobook.addCategory("Author Result");
            }

            // Parse date from time.entry-date
            Element dateElement = post.selectFirst("time.entry-date");
            if (dateElement == null) {
                dateElement = post.selectFirst(".posted-on time, .entry-date");
            }

            if (dateElement != null) {
                String date = dateElement.text().trim();
                audiobook.setPublishedDate(date);
            }

            // Parse author from title if present (format: "Author – Book Title")
//            if (audiobook.getTitle() != null && audiobook.getTitle().contains("–")) {
//                String[] parts = audiobook.getTitle().split("–");
//                if (parts.length > 1) {
//                    audiobook.setAuthor(parts[0].trim());
//                }
//            }

            Log.d(TAG, "Parsed author result: " + audiobook.getTitle());
        } catch (Exception e) {
            Log.e(TAG, "Error parsing author result post", e);
        }
    }

    /**
     * Parse audiobook from post element based on audiobookcard.txt structure
     */


    private Audiobook parseAudiobookFromPost(Element post, String location) {
        try {
            Audiobook audiobook = new Audiobook();

            switch (location) {
                case "category":
                    parseCategoryPost(post, audiobook);
                    break;
                case "home":
                    parseHomePost(post, audiobook);
                    break;
                case "random":
                    parseRandomPost(post, audiobook);
                    break;
                case "search":
                    parseSearchPost(post, audiobook);
                    break;
                case "author":
                    parseAuthorBooksPost(post, audiobook);
                    break;
                default:
                    // Default parsing logic
                    parseCategoryPost(post, audiobook);
                    break;
            }

            // Parse author from title if present (common across all locations)
            if (audiobook.getTitle() != null && audiobook.getTitle().contains("–")) {
                String[] parts = audiobook.getTitle().split("–");
                if (parts.length > 1) {
                    audiobook.setAuthor(parts[0].trim());
                }
            }

            return audiobook;
        } catch (Exception e) {
            Log.e(TAG, "Error parsing audiobook from post at location: " + location, e);
            return null;
        }
    }

    private void parseHomePost(Element post, Audiobook audiobook) {
    }

    private void parseRandomPost(Element post, Audiobook audiobook) {
        // Parse title from .pt-cv-title a
        String imageurlhd="";
        Element titleElement = post.selectFirst(".pt-cv-title a");
        if (titleElement != null) {
            String title = titleElement.text().trim().replace("Audiobook", "");
            String url = titleElement.attr("href");
            audiobook.setTitle(title);
            //imageurlhd=getImageUrlHd(url);
            audiobook.setUrl(url);
        }

        // Parse image from .pt-cv-thumbnail or a.pt-cv-href-thumbnail img
        Element imgElement = post.selectFirst("img.pt-cv-thumbnail");
        Log.i(TAG, "parseRandomPost: "+imgElement);
        if (imgElement == null) {
            imgElement = post.selectFirst("a.pt-cv-href-thumbnail img");
            if (!imageurlhd.isEmpty()) {
                audiobook.setImageUrl(imageurlhd);
            }
        }

        if (imgElement != null) {
            if (!imageurlhd.isEmpty()) {
                audiobook.setImageUrl(imageurlhd);
            } else {
                //String imageUrl = getHighestResolutionImage(imgElement);
                String imageUrl = getCardImageUrl(imgElement);
                Log.i(TAG, "parseRandomPost imageUrl: " + imageUrl);

                if (imageUrl.contains("SL500")){
                    Log.i(TAG, "contains SL500: ");
                    audiobook.setImageUrl(removeDimensions(imageUrl));
                } else {
                    audiobook.setImageUrl(removeDimensions(imageUrl));
                }
            }
        }


        // Set default values for random/home page posts
        audiobook.addCategory("Featured");
        audiobook.setPublishedDate("Recent");
    }



    private void parseCategoryPost(Element post, Audiobook audiobook) {
        try {
            String imageurlhd="";
            // Parse title from h2.title-post a
            Element titleElement = post.selectFirst("h2.title-post a");
            if (titleElement != null) {
                String title = titleElement.text().trim().replace("Audiobook", "").trim();
                String url = titleElement.attr("href");
                audiobook.setTitle(title);
                //imageurlhd=getImageUrlHd(url);
                audiobook.setUrl(url);
            }

            // Parse image from .post-cover img
            Element imgElement = post.selectFirst("img");
            Log.i(TAG, "parseAudiobookFromPost imgElement: "+imgElement);
            if (imgElement != null ) {
                if (!imageurlhd.isEmpty()) {
                    audiobook.setImageUrl(imageurlhd);
                } else {
                    String src = getCardImageUrl(imgElement);

                    if (src.contains("SL500")){
                        Log.i(TAG, "contains SL500: ");
                        audiobook.setImageUrl(removeDimensions(src));
                    } else {
                        audiobook.setImageUrl(removeDimensions(src));
                    }
                }
            }

            // Parse categories from .post-meta-category a
            Elements categoryElements = post.select(".post-meta-category a[rel=category tag]");
            if (!categoryElements.isEmpty()) {
                for (Element cat : categoryElements) {
                    audiobook.addCategory(cat.text());
                }
            } else {
                audiobook.addCategory("Uncategorized");
            }

            // Parse date from time.entry-date
            Element dateElement = post.selectFirst("time.entry-date");
            if (dateElement != null) {
                String date = dateElement.text().trim();
                audiobook.setPublishedDate(date);
            }

            // Parse author from title if present (format: "Author – Book Title")
            if (audiobook.getTitle() != null && audiobook.getTitle().contains("–")) {
                String[] parts = audiobook.getTitle().split("–");
                if (parts.length > 1) {
                    audiobook.setAuthor(parts[0].trim());
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error parsing audiobook from post", e);
        }
    }

    public static String removeDimensions(String url) {
        return url.replaceAll("-(\\d+)x(\\d+)(?=\\.[^.]+$)", "");
    }

    /**
     * Fetch audiobook details from detail page
     */
    public void getAudiobookDetails(String url, Callback<Audiobook> callback) {
        executor.execute(() -> {
            try {
                Document doc = Jsoup.connect(url)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                Audiobook audiobook = new Audiobook();

                // Parse title
                Element titleElement = doc.selectFirst("h1.title-page, h1.entry-title, .post-single h1");
                if (titleElement != null) {
                    // Usually "Author – Title Audiobook", but some pages have no author prefix.
                    Log.i(TAG, "getAudiobookDetails: "+titleElement.text().trim());
                    String rawTitle = titleElement.text().trim();
                    int dashIndex = rawTitle.indexOf('–');
                    if (dashIndex > 0) {
                        audiobook.setAuthor(rawTitle.substring(0, dashIndex).trim());
                        audiobook.setTitle(rawTitle.substring(dashIndex + 1).replace("Audiobook", "").trim());
                    } else {
                        audiobook.setTitle(rawTitle.replace("Audiobook", "").trim());
                    }
                }

                // Parse image
                // Parse image - get highest resolution from srcset
                Element imgElement = doc.selectFirst(".post-single img, .entry-content img, .post-cover img");
                if (imgElement != null) {
                    String imageUrl = getHighestResolutionImage(imgElement);
                    audiobook.setImageUrl(imageUrl);
                }

                // Parse description/content
                Element contentElement = doc.selectFirst(".post-single .collapseomatic_content, .entry-content, .post-content");
                if (contentElement != null) {
                    // Get text content, limiting length
                    String text = contentElement.text();
                    if (text.length() > 500) {
                        text = text.substring(0, 497) + "...";
                    }
                    audiobook.setDescription(text);
                }

                // Parse audio URLs from audio elements
                Elements audioElements = doc.select("audio source[src]");
                List<String> audioUrls = new ArrayList<>();
                List<String> trackNames = new ArrayList<>();

                for (int i = 0; i < audioElements.size(); i++) {
                    Element audioSrc = audioElements.get(i);
                    String src = audioSrc.attr("src");
                    if (!src.isEmpty()) {
                        audioUrls.add(src);
                        trackNames.add("Track " + (i + 1));
                    }
                }

                // Also check for direct audio src attributes
                if (audioUrls.isEmpty()) {
                    Elements directAudio = doc.select("audio[src]");
                    for (Element audio : directAudio) {
                        String src = audio.attr("src");
                        if (!src.isEmpty() && !audioUrls.contains(src)) {
                            audioUrls.add(src);
                            trackNames.add("Track " + audioUrls.size());
                        }
                    }
                }

                // Look for iframe embedded players
                if (audioUrls.isEmpty()) {
                    Elements iframes = doc.select("iframe[src*='audio'], iframe[src*='player']");
                    for (Element iframe : iframes) {
                        String src = iframe.attr("src");
                        Log.d(TAG, "Found iframe: " + src);
                        // Extract audio URL from iframe if possible
                    }
                }

                audiobook.setAudioUrls(audioUrls);
                audiobook.setTrackNames(trackNames);

                // Parse categories from meta
                Elements categoryElements = doc.select(".post-meta-category a[rel=category tag]");
                for (Element cat : categoryElements) {
                    audiobook.addCategory(cat.text());
                }

                // Parse author
//                Element authorElement = doc.selectFirst(".post-meta a[rel=author], .author-name");
//                if (authorElement != null) {
//                    audiobook.setAuthor(authorElement.text().trim());
//                }

                // Parse author + author URL from the tags.
                // The author is the first tag that points at an /Author/ archive page.
                Element authorTag = doc.selectFirst(".tags-links a[href*='/Author/']");
                if (authorTag == null) {
                    Elements authorUrlElements = doc.select(".tags-links a");
                    if (!authorUrlElements.isEmpty()) {
                        authorTag = authorUrlElements.first();
                    }
                }
                if (authorTag != null) {
                    String authorUrl = authorTag.attr("href");
                    String authorName = authorTag.text().trim();
                    Log.i(TAG, "authorUrlElement: " + authorName);
                    Log.i(TAG, "authorUrlElement: " + authorUrl);
                    audiobook.setAuthorUrl(authorUrl);
                    // Only fill in the author if the page heading did not already give us one.
                    if ((audiobook.getAuthor() == null || audiobook.getAuthor().isEmpty()) && !authorName.isEmpty()) {
                        audiobook.setAuthor(authorName);
                    }
                }

                // Parse date
                Element dateElement = doc.selectFirst(".entry-date, time[datetime]");
                if (dateElement != null) {
                    audiobook.setPublishedDate(dateElement.text().trim());
                }

                audiobook.setUrl(url);

                mainHandler.post(() -> callback.onSuccess(audiobook));
            } catch (IOException e) {
                Log.e(TAG, "Error fetching audiobook details", e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }


    private String getHighestResolutionImage(Element imgElement) {
        String srcset = imgElement.attr("srcset");
        Log.i(TAG, "srcset: "+srcset);

        if (srcset != null && !srcset.isEmpty()) {
            String[] sources = srcset.split(",");
            String highestResUrl = "";
            int highestWidth = 0;

            for (String source : sources) {
                source = source.trim();
                String[] parts = source.split("\\s+"); // Split by whitespace

                if (parts.length >= 2) {
                    String url = parts[0];
                    String widthStr = parts[1].replace("w", "");

                    try {
                        int width = Integer.parseInt(widthStr);
                        if (width > highestWidth) {
                            highestWidth = width;
                            highestResUrl = url;
                        }
                    } catch (NumberFormatException e) {
                        Log.e(TAG, "Error parsing width from srcset", e);
                    }
                }
            }

            if (!highestResUrl.isEmpty()) {
                Log.i(TAG, "getHighestResolutionImage: "+highestResUrl);
                return highestResUrl;
            }
        }

        return getCardImageUrl(imgElement);
    }

    /**
     * Extract a usable thumbnail URL from lazy-loaded WordPress image markup.
     */
    private String getCardImageUrl(Element imgElement) {
        String[] attributes = {"data-lazy-src", "data-src", "data-original", "data-srcset", "srcset", "src"};
        for (String attribute : attributes) {
            String value = imgElement.attr(attribute).trim();
            if (value.isEmpty()) {
                continue;
            }

            // srcset values contain one or more URL/descriptor pairs.
            if (attribute.endsWith("srcset")) {
                value = value.split(",")[0].trim().split("\\s+")[0];
            }

            if (value.startsWith("data:image/") || value.isEmpty()) {
                continue;
            }

            String absoluteUrl = imgElement.absUrl(attribute);
            return absoluteUrl.isEmpty() ? value : absoluteUrl;
        }
        return "";
    }

    /**
     * Fetch all categories from the website
     */
    public void getCategories(Callback<List<Category>> callback) {
        executor.execute(() -> {
            try {
                List<Category> categories = new ArrayList<>();

                // The homepage category widget has names only. The /category/ 404
                // response intentionally contains the complete widget with counts.
                Document doc = Jsoup.connect(CATEGORY_INDEX_URL)
                        .timeout(TIMEOUT)
                        .ignoreHttpErrors(true)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                //Log.i(TAG, "getCategories: "+ doc.html());

                Elements categoryItems = new Elements();
                for (Element widget : doc.select("div.widget.widget_categories")) {
                    Elements candidateItems = widget.select("ul > li.cat-item");
                    if (candidateItems.stream().anyMatch(item -> item.text().matches(".*\\(\\d+\\).*"))) {
                        categoryItems = candidateItems;
                        break;
                    }
                }

                for (Element item : categoryItems) {
                    Element link = item.selectFirst("a");
                    if (link != null) {
                        String name = link.text();
                        String url = link.attr("href");
                        // Extract book count from the category text
                        // WordPress typically formats as "Category Name (count)"
                        int itemCount = 0;
                        String fullText = item.text();
                        // Look for pattern like "(25)" at the end of the text
                        int parenStart = fullText.lastIndexOf('(');
                        int parenEnd = fullText.lastIndexOf(')');
                        if (parenStart >= 0 && parenEnd > parenStart) {
                            String countStr = fullText.substring(parenStart + 1, parenEnd);
                            try {
                                itemCount = Integer.parseInt(countStr.trim());
                            } catch (NumberFormatException e) {
                                Log.w(TAG, "Could not parse category count: " + countStr);

                            }
                        }
                        if (!name.isEmpty() && !url.isEmpty()) {
                            Category category = new Category(name, url);
                            category.setItemCount(itemCount);
                            categories.add(category);
                        }
                    }
                }

                // If no categories found, create default categories based on common audiobook genres
                if (categories.isEmpty()) {
                    categories = getDefaultCategories();
                }

                List<Category> finalCategories = categories;
                mainHandler.post(() -> callback.onSuccess(finalCategories));
            } catch (IOException e) {
                Log.e(TAG, "Error fetching categories", e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Fetch navigation items from nav.txt structure
     */
    public void getNavigationItems(Callback<List<NavItem>> callback) {
        executor.execute(() -> {
            List<NavItem> navItems = new ArrayList<>();

            // Based on nav.txt structure
            NavItem home = new NavItem("Home", BASE_URL, false);
            home.setIcon("home");
            navItems.add(home);

            NavItem bestsellers = new NavItem("Bestsellers", BASE_URL + "category/bestsellers/", true);
            bestsellers.setCategory(true);
            navItems.add(bestsellers);

            NavItem action = new NavItem("Action", BASE_URL + "category/action/", true);
            action.setCategory(true);
            navItems.add(action);

            NavItem fantasy = new NavItem("Fantasy", BASE_URL + "category/audio-fantasy/", true);
            fantasy.setCategory(true);
            navItems.add(fantasy);

            // Create parent item for Harry Potter
            NavItem harryPotter = new NavItem("Harry Potter", BASE_URL + "?s=harry+potter", false);
            NavItem jimDale = new NavItem("Jim Dale", BASE_URL + "?s=harry+potter+jim+dale", false);
            NavItem stephenFry = new NavItem("Stephen Fry", BASE_URL + "?s=harry+potter+stephen+fry", false);
            harryPotter.addSubItem(jimDale);
            harryPotter.addSubItem(stephenFry);
            navItems.add(harryPotter);

            // Create parent item for Fifty Shades
            NavItem fiftyShades = new NavItem("Fifty Shades", BASE_URL + "?s=shades+", false);
            NavItem grey = new NavItem("Grey", BASE_URL + "grey-e-l-james/", false);
            NavItem darker = new NavItem("Darker", BASE_URL + "e-l-james-darker-audiobook/", false);
            NavItem freed = new NavItem("Freed", BASE_URL + "freed-fifty-shades-freed-as-told-by-christian-audiobook/", false);
            fiftyShades.addSubItem(grey);
            fiftyShades.addSubItem(darker);
            fiftyShades.addSubItem(freed);
            navItems.add(fiftyShades);

            NavItem romance = new NavItem("Romance", BASE_URL + "category/audiobooks-romance/", true);
            romance.setCategory(true);
            navItems.add(romance);

            NavItem mystery = new NavItem("Mystery", BASE_URL + "category/mystery/", true);
            mystery.setCategory(true);
            navItems.add(mystery);

            NavItem thriller = new NavItem("Thriller", BASE_URL + "category/thriller/", true);
            thriller.setCategory(true);
            navItems.add(thriller);

            mainHandler.post(() -> callback.onSuccess(navItems));
        });
    }

    /**
     * Search for audiobooks by query
     * URL format: https://goldenaudiobooks.com/?s=search+term
     */
    public void getSearchResultsAudiobooks(String searchQuery, Callback<List<Audiobook>> callback) {
        executor.execute(() -> {
            try {
                List<Audiobook> audiobooks = new ArrayList<>();

                // Construct search URL - replace spaces with +
                String encodedQuery = searchQuery.replace(" ", "+");
                String searchUrl = BASE_URL + "?s=" + encodedQuery;

                Log.d(TAG, "Searching for: " + searchQuery + " at URL: " + searchUrl);

                Document doc = Jsoup.connect(searchUrl)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();
                cachedFirstPageQuery = searchQuery.trim();
                cachedFirstPageNextUrl = parseNextPageUrl(doc);
                hasCachedFirstPageNextUrl = true;

                // Parse posts from search results - use the structure from search results
                Elements posts = doc.select("li.ilovewp-post");
                if (posts.isEmpty()) {
                    posts = doc.select("article[id^=post-]");
                }
                if (posts.isEmpty()) {
                    posts = doc.select("article.post");
                }
                if (posts.isEmpty()) {
                    posts = doc.select(".search-result, .result-item");
                }

                Log.d(TAG, "Search found " + posts.size() + " posts for query: " + searchQuery);

                for (Element post : posts) {
                    Audiobook audiobook = parseAudiobookFromPost(post, "search");
                    if (audiobook != null && audiobook.getTitle() != null && !audiobook.getTitle().isEmpty()) {
                        audiobooks.add(audiobook);
                    }
                }

                // If no results found, try alternate selectors
                if (audiobooks.isEmpty()) {
                    Log.d(TAG, "No results found with primary selector, trying alternatives");
                    audiobooks = parseFromAlternateSelectors(doc);
                }

                List<Audiobook> finalAudiobooks = audiobooks;
                mainHandler.post(() -> callback.onSuccess(finalAudiobooks));
            } catch (IOException e) {
                Log.e(TAG, "Error searching for audiobooks: " + searchQuery, e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Parse audiobook from search results
     * Based on the search results HTML structure
     */
    private void parseSearchPost(Element post, Audiobook audiobook) {
        try {
            // Parse title from h2.title-post a (same as category structure)
            Element titleElement = post.selectFirst("h2.title-post a");
            if (titleElement == null) {
                // Try alternate selectors for search results
                titleElement = post.selectFirst(".entry-title a, .post-title a, h2 a");
            }

            if (titleElement != null) {
                String title = titleElement.text().trim().replace("Audiobook", "");
                String url = titleElement.attr("href");
                audiobook.setTitle(title);
                audiobook.setUrl(url);
                Log.d(TAG, "Search result title: " + title);
            }

            // Parse image from .post-cover img or img attachment
            Element imgElement = post.selectFirst("img");
            if (imgElement != null) {
                String imageUrl = getCardImageUrl(imgElement);
                if (imageUrl.contains("SL500")){
                    Log.i(TAG, "contains SL500: ");
                    audiobook.setImageUrl(removeDimensions(imageUrl));
                } else {
                    audiobook.setImageUrl(removeDimensions(imageUrl));
                    Log.d(TAG, "Search result image: " + removeDimensions(imageUrl));
                }
            }

            // Parse categories from .post-meta-category a
            Elements categoryElements = post.select(".post-meta-category a[rel=category tag]");
            if (!categoryElements.isEmpty()) {
                for (Element cat : categoryElements) {
                    audiobook.addCategory(cat.text());
                }
            } else {
                audiobook.addCategory("Search Result");
            }

            // Parse date from time.entry-date
            Element dateElement = post.selectFirst("time.entry-date");
            if (dateElement == null) {
                dateElement = post.selectFirst(".posted-on time, .entry-date");
            }

            if (dateElement != null) {
                String date = dateElement.text().trim();
                audiobook.setPublishedDate(date);
            }

            // Parse author from title if present (format: "Author – Book Title")
            if (audiobook.getTitle() != null && audiobook.getTitle().contains("–")) {
                String[] parts = audiobook.getTitle().split("–");
                if (parts.length > 1) {
                    audiobook.setAuthor(parts[0].trim());
                }
            }

            Log.d(TAG, "Parsed search result: " + audiobook.getTitle());
        } catch (Exception e) {
            Log.e(TAG, "Error parsing search result post", e);
        }
    }

    /**
     * Parse from alternate selectors when main selector fails
     */
    private List<Audiobook> parseFromAlternateSelectors(Document doc) {
        List<Audiobook> audiobooks = new ArrayList<>();

        // Try different selectors
        Elements posts = doc.select(".arpw-random-post li, .random-post li, .widget li");
        for (Element post : posts) {
            Audiobook audiobook = parseAudiobookFromPost(post,"random");
            if (audiobook != null && audiobook.getTitle() != null) {
                audiobooks.add(audiobook);
            }
        }

        return audiobooks;
    }

    /**
     * Get default categories based on categories.txt structure
     */
    private List<Category> getDefaultCategories() {
        List<Category> categories = new ArrayList<>();

        String[][] defaultCategories = {
                {"Action", "https://goldenaudiobooks.com/category/action/"},
                {"Adults", "https://goldenaudiobooks.com/category/adults-audios/"},
                {"Adventure", "https://goldenaudiobooks.com/category/adventure/"},
                {"Autobiography & Biographies", "https://goldenaudiobooks.com/category/autobiography-biographies/"},
                {"Bestsellers", "https://goldenaudiobooks.com/category/bestsellers/"},
                {"Business", "https://goldenaudiobooks.com/category/business/"},
                {"Children", "https://goldenaudiobooks.com/category/children/"},
                {"Classic", "https://goldenaudiobooks.com/category/classic/"},
                {"Crime", "https://goldenaudiobooks.com/category/crime-audiobooks/"},
                {"Fantasy", "https://goldenaudiobooks.com/category/audio-fantasy/"},
                {"Historical Fiction", "https://goldenaudiobooks.com/category/historical-fiction/"},
                {"History", "https://goldenaudiobooks.com/category/history/"},
                {"Horror", "https://goldenaudiobooks.com/category/horror/"},
                {"Humor", "https://goldenaudiobooks.com/category/humors/"},
                {"Mystery", "https://goldenaudiobooks.com/category/mystery/"},
                {"Romance", "https://goldenaudiobooks.com/category/audiobooks-romance/"},
                {"Sci-Fi", "https://goldenaudiobooks.com/category/science-fiction-audiobooks/"},
                {"Self-help", "https://goldenaudiobooks.com/category/self-help/"},
                {"Spiritual & Religious", "https://goldenaudiobooks.com/category/spiritual-religious/"},
                {"Teen & Young Adult", "https://goldenaudiobooks.com/category/teen-and-young-adult/"},
                {"Thriller", "https://goldenaudiobooks.com/category/thriller/"},
                {"Westerns", "https://goldenaudiobooks.com/category/westerns/"}
        };

        for (String[] cat : defaultCategories) {
            categories.add(new Category(cat[0], cat[1]));
        }

        return categories;
    }


    /**
     * Search for audiobooks by URL (for pagination)
     */
    public void getSearchResultsFromUrl(String url, Callback<List<Audiobook>> callback) {
        executor.execute(() -> {
            try {
                List<Audiobook> audiobooks = new ArrayList<>();

                Log.d(TAG, "Fetching search results from URL: " + url);

                Document doc = Jsoup.connect(url)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                // Parse posts from search results - use the structure from search results
                Elements posts = doc.select("li.ilovewp-post");
                if (posts.isEmpty()) {
                    posts = doc.select("article[id^=post-]");
                }
                if (posts.isEmpty()) {
                    posts = doc.select("article.post");
                }
                if (posts.isEmpty()) {
                    posts = doc.select(".search-result, .result-item");
                }

                Log.d(TAG, "Pagination found " + posts.size() + " posts");

                for (Element post : posts) {
                    Audiobook audiobook = parseAudiobookFromPost(post, "search");
                    if (audiobook != null && audiobook.getTitle() != null && !audiobook.getTitle().isEmpty()) {
                        audiobooks.add(audiobook);
                    }
                }

                List<Audiobook> finalAudiobooks = audiobooks;
                mainHandler.post(() -> callback.onSuccess(finalAudiobooks));
            } catch (IOException e) {
                Log.e(TAG, "Error fetching search results from URL: " + url, e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Parse the next page URL from pagination
     * Looks for .nav-previous a[href] element which contains "Older Posts" link
     */
    public void getNextPageUrl(String searchQuery, int currentPage, Callback<String> callback) {
        executor.execute(() -> {
            try {
                if (currentPage == 1 && hasCachedFirstPageNextUrl
                        && searchQuery.trim().equals(cachedFirstPageQuery)) {
                    String cachedUrl = cachedFirstPageNextUrl;
                    hasCachedFirstPageNextUrl = false;
                    mainHandler.post(() -> callback.onSuccess(cachedUrl));
                    return;
                }

                // Construct search URL
                String encodedQuery = searchQuery.replace(" ", "+");
                String searchUrl;

                if (currentPage == 1) {
                    searchUrl = BASE_URL + "?s=" + encodedQuery;
                } else {
                    searchUrl = BASE_URL + "page/" + currentPage + "/?s=" + encodedQuery;
                }

                Log.d(TAG, "Checking next page from URL: " + searchUrl);

                Document doc = Jsoup.connect(searchUrl)
                        .timeout(TIMEOUT)
                        .userAgent("Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.101 Mobile Safari/537.36")
                        .get();

                // Parse next page URL from .nav-previous a[href]
                String nextPageUrl = parseNextPageUrl(doc);

                Log.d(TAG, "Next page URL: " + nextPageUrl);

                String finalNextPageUrl = nextPageUrl;
                mainHandler.post(() -> callback.onSuccess(finalNextPageUrl));
            } catch (IOException e) {
                Log.e(TAG, "Error getting next page URL for query: " + searchQuery, e);
                mainHandler.post(() -> callback.onError(e));
            }
        });
    }

    /**
     * Parse the next page URL from pagination element
     * HTML structure: <div class="nav-previous"><a href="https://goldenaudiobooks.com/page/2/?s=Lee+child&amp;id=28332">...
     */
    private String parseNextPageUrl(Document doc) {
        try {
            // Try multiple selectors for pagination links
            Element nextPageLink = doc.selectFirst(".nav-previous a");
            if (nextPageLink == null) {
                nextPageLink = doc.selectFirst(".nav-next a");
            }
            if (nextPageLink == null) {
                nextPageLink = doc.selectFirst("a.page-numbers[href]");
            }

            if (nextPageLink != null) {
                String href = nextPageLink.attr("href");
                if (!href.isEmpty()) {
                    Log.d(TAG, "Found next page URL: " + href);
                    return href;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing next page URL", e);
        }
        return null;
    }

    /**
     * Shutdown the executor
     */
    public void shutdown() {
        executor.shutdown();
    }
}
