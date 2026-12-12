package com.github.paicoding.forum.service.article.service;

import com.github.paicoding.forum.api.model.enums.PushStatusEnum;
import com.github.paicoding.forum.core.util.MarkdownConverter;
import com.github.paicoding.forum.service.article.repository.dao.ArticleDao;
import com.github.paicoding.forum.service.article.repository.entity.ArticleDO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从已发布的获取指南提取项目入口，不产生阅读计数，也不受读者所选历史版本影响。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StarProjectService {
    private static final String GUIDE_SLUG = "ai-agent-projects-guide";
    private static final Pattern EXTRA_VERSION = Pattern.compile("^\\s*[+＋]\\s*([A-Za-z][A-Za-z0-9.#]*)\\s*版本");
    private static final Pattern PROJECT_PAGE = Pattern.compile(
            "(?:https://(?:(?:www\\.)?paicoding\\.com|resume\\.paicoding\\.com|javabetter\\.cn))?/(?!/)[a-zA-Z0-9_./-]*");

    private final ArticleDao articleDao;
    private final ArticleEditionService editionService;

    /** 按指南顺序返回链接与名称。使用站点已有的五分钟缓存，指南缺失时仍可正常登录。 */
    @Cacheable(cacheNames = "starProjects", cacheManager = "caffeineCacheManager", sync = true)
    public Map<String, String> projects() {
        try {
            ArticleDO guide = articleDao.getByUrlSlug(GUIDE_SLUG);
            if (guide == null || !Objects.equals(guide.getStatus(), PushStatusEnum.ONLINE.getCode())) {
                return Collections.emptyMap();
            }
            String markdown;
            if (guide.getCurrentEditionId() == null) {
                markdown = articleDao.findLatestDetail(guide.getId()).getContent();
            } else {
                Long detailId = editionService.resolve(guide, guide.getCurrentEditionId()).getSelectedDetailId();
                markdown = editionService.publicSnapshot(guide.getId(), guide.getCurrentEditionId(), detailId).getContent();
            }
            return projectLinks(MarkdownConverter.markdownToHtml(markdown));
        } catch (RuntimeException e) {
            log.warn("星球项目指南读取失败，保留指南入口", e);
            return Collections.emptyMap();
        }
    }

    // 指南可用 Markdown 链接标题指定简称。旧链接去掉“类似…的”“…项目”等长前缀。
    private static String projectName(Element link) {
        String title = link.attr("title").trim();
        if (!title.isEmpty()) {
            return title;
        }
        String name = link.text().replaceFirst("^(?:类似.+?的|.{4,}?项目)\\s*(?=\\S)", "");
        // 指南有“[知识库Java版本](链接)+Go版本（说明）”的写法，只补上紧随其后的版本名。
        if (name.endsWith("版本") && link.nextSibling() instanceof TextNode) {
            Matcher version = EXTRA_VERSION.matcher(((TextNode) link.nextSibling()).text());
            if (version.find()) {
                name = name.substring(0, name.length() - 2).trim() + " + " + version.group(1);
            }
        }
        return name.replaceAll("(?<=\\p{IsHan})(?=[A-Za-z])|(?<=[A-Za-z])(?=\\p{IsHan})", " ");
    }

    // 只取“项目源码”下第一份列表的公开项目链接，不展示说明、申请地址或后续会员内容。
    static Map<String, String> projectLinks(String html) {
        Element heading = Jsoup.parseBodyFragment(html).selectFirst("h2:matchesOwn(^项目源码$), h3:matchesOwn(^项目源码$)");
        if (heading == null) {
            return Collections.emptyMap();
        }
        Map<String, String> projects = new LinkedHashMap<>();
        for (Element block = heading.nextElementSibling(); block != null; block = block.nextElementSibling()) {
            if (block.tagName().matches("h[1-6]")) {
                break;
            }
            if (!block.is("ul, ol")) {
                continue;
            }
            for (Element item : block.children()) {
                Element link = item.selectFirst("a[href]");
                if (link == null || link.text().isEmpty()) {
                    continue;
                }
                String href = link.attr("href");
                if (PROJECT_PAGE.matcher(href).matches() && !href.contains("..")) {
                    projects.putIfAbsent(href, projectName(link));
                }
            }
            break;
        }
        return Collections.unmodifiableMap(projects);
    }
}
