package com.github.paicoding.forum.service.article.service;

import com.github.paicoding.forum.api.model.enums.PushStatusEnum;
import com.github.paicoding.forum.api.model.vo.article.dto.ArticleReadingContextDTO;
import com.github.paicoding.forum.service.article.repository.dao.ArticleDao;
import com.github.paicoding.forum.service.article.repository.entity.ArticleDO;
import com.github.paicoding.forum.service.article.repository.entity.ArticleDetailDO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class StarProjectServiceTest {
    private final ArticleDao articles = mock(ArticleDao.class);
    private final ArticleEditionService editions = mock(ArticleEditionService.class);
    private final StarProjectService service = new StarProjectService(articles, editions);

    private ArticleDO guide() {
        ArticleDO article = new ArticleDO();
        article.setId(32L);
        article.setStatus(PushStatusEnum.ONLINE.getCode());
        when(articles.getByUrlSlug("ai-agent-projects-guide")).thenReturn(article);
        return article;
    }

    @Test
    void followsGuideOrderAndOnlyExportsPublicProjectLinks() {
        guide();
        ArticleDetailDO detail = new ArticleDetailDO();
        detail.setContent("## 项目源码\n\n[星球同步](https://t.zsxq.com/example)\n\n"
                + "- [求职派](https://paicoding.com/column/jobclaw)（进度）\n"
                + "- [**新项目**](/new-project)\n"
                + "- [重复](/new-project)\n"
                + "- [派简历](https://resume.paicoding.com/)\n"
                + "- [站外](https://paicoding.com.example.com/test)\n"
                + "- [邀请](/invite?code=123)\n- [不安全](javascript:alert)\n- 其他说明\n\n"
                + "## 申请流程\n\n- [内部链接](/internal)");
        when(articles.findLatestDetail(32L)).thenReturn(detail);
        Map<String, String> items = service.projects();
        assertEquals(Arrays.asList("求职派", "新项目", "派简历"), new ArrayList<>(items.values()));
        assertEquals("新项目", items.get("/new-project"));
    }

    @Test
    void displaysShortNamesWithoutMaintainingASeparateProjectList() {
        String html = "<h2>项目源码</h2><ul>"
                + "<li><a href='/one'>类似工具的NewAgent</a></li>"
                + "<li><a href='/two'>企业级工作流项目PaiFlow</a></li>"
                + "<li><a href='/three' title='新工具'>新工具的完整标题</a></li>"
                + "<li><a href='/four'>派聪明RAG</a></li>"
                + "<li><a href='/five'>知识库Java版本</a>+Go版本（其他说明）</li></ul>";
        assertEquals(Arrays.asList("NewAgent", "PaiFlow", "新工具", "派聪明 RAG", "知识库 Java + Go"),
                new ArrayList<>(StarProjectService.projectLinks(html).values()));
    }

    @Test
    void readsPublishedSnapshotInsteadOfLatestDraft() {
        ArticleDO guide = guide();
        guide.setCurrentEditionId(5L);
        ArticleReadingContextDTO current = new ArticleReadingContextDTO();
        current.setSelectedDetailId(8L);
        when(editions.resolve(guide, 5L)).thenReturn(current);
        ArticleDetailDO published = new ArticleDetailDO();
        published.setContent("## 项目源码\n\n1. [项目 A](/project-a)");
        when(editions.publicSnapshot(32L, 5L, 8L)).thenReturn(published);
        assertEquals(Collections.singletonMap("/project-a", "项目 A"), service.projects());
        verify(articles, never()).findLatestDetail(anyLong());
    }

    @Test
    void missingOrUnpublishedGuideAndStructuralChangesFailClosed() {
        assertTrue(service.projects().isEmpty());
        guide().setStatus(PushStatusEnum.REVIEW.getCode());
        assertTrue(service.projects().isEmpty());
        verify(articles, never()).findLatestDetail(anyLong());
        assertTrue(StarProjectService.projectLinks("<h2>项目源码</h2><h2>其他章节</h2>"
                + "<ul><li><a href='/other'>非项目</a></li></ul>").isEmpty());
    }
}
