package com.github.paicoding.forum.web.front.article.view;

import com.github.paicoding.forum.api.model.context.ReqInfoContext;
import com.github.paicoding.forum.api.model.enums.ArticleReadTypeEnum;
import com.github.paicoding.forum.api.model.enums.column.ColumnArticleReadEnum;
import com.github.paicoding.forum.api.model.enums.column.ColumnTypeEnum;
import com.github.paicoding.forum.api.model.enums.user.UserAIStatEnum;
import com.github.paicoding.forum.api.model.vo.article.dto.ArticleDTO;
import com.github.paicoding.forum.api.model.vo.article.dto.ColumnDTO;
import com.github.paicoding.forum.api.model.vo.user.dto.BaseUserInfoDTO;
import com.github.paicoding.forum.api.model.vo.user.dto.UserStatisticInfoDTO;
import com.github.paicoding.forum.core.util.SpringUtil;
import com.github.paicoding.forum.service.article.repository.entity.ColumnArticleDO;
import com.github.paicoding.forum.service.article.service.ArticleReadService;
import com.github.paicoding.forum.service.article.service.ColumnService;
import com.github.paicoding.forum.service.article.service.StarProjectService;
import com.github.paicoding.forum.service.comment.service.CommentReadService;
import com.github.paicoding.forum.service.sidebar.service.SidebarService;
import com.github.paicoding.forum.service.user.service.UserService;
import com.github.paicoding.forum.web.config.GlobalViewConfig;
import com.github.paicoding.forum.web.front.article.extra.ArticleReadViewServiceExtend;
import com.github.paicoding.forum.web.global.SeoInjectService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.ui.ExtendedModelMap;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class StarAccessViewTest {
    private final StarProjectService projects = mock(StarProjectService.class);
    private final GlobalViewConfig config = new GlobalViewConfig();
    private final ReqInfoContext.ReqInfo request = new ReqInfoContext.ReqInfo();
    private ApplicationContext previous;

    @BeforeEach
    void init() {
        previous = SpringUtil.getContext();
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(SeoInjectService.class)).thenReturn(mock(SeoInjectService.class));
        new SpringUtil().setApplicationContext(context);
        ReqInfoContext.addReqInfo(request);
        config.setZsxqArticleReadCount("15");
        when(projects.projects()).thenReturn(Collections.emptyMap());
    }

    @AfterEach
    void resetContext() {
        ReqInfoContext.clear();
        new SpringUtil().setApplicationContext(previous);
    }

    private ArticleDTO article() {
        ArticleDTO article = new ArticleDTO();
        article.setArticleId(503L);
        article.setAuthor(1L);
        article.setTitle("星球文章");
        article.setReadType(ArticleReadTypeEnum.STAR_READ.getType());
        article.setContent("## 试读章节\n\n正文");
        return article;
    }

    @Test
    void missingGuideStillShowsUnlockActionsToGuestsButNotAuthors() throws Exception {
        ArticleViewController controller = new ArticleViewController();
        ArticleReadService articles = mock(ArticleReadService.class);
        when(articles.queryFullArticleInfo(eq(503L), any())).thenAnswer(call -> article());
        ArticleReadViewServiceExtend read = new ArticleReadViewServiceExtend();
        setField(read, "globalViewConfig", config);
        UserService users = mock(UserService.class);
        when(users.queryUserInfoWithStatistic(1L)).thenReturn(new UserStatisticInfoDTO());
        setField(controller, "articleReadViewServiceExtend", read);
        setField(controller, "articleService", articles);
        setField(controller, "userService", users);
        setField(controller, "commentService", mock(CommentReadService.class));
        setField(controller, "sidebarService", mock(SidebarService.class));
        setField(controller, "starProjectService", projects);

        ExtendedModelMap guest = new ExtendedModelMap();
        controller.detailByArticleId(503L, guest);
        assertEquals(Collections.emptyMap(), guest.get("starProjects"));
        request.setUser(new BaseUserInfoDTO().setUserId(1L));
        request.setUserId(1L);
        ExtendedModelMap author = new ExtendedModelMap();
        controller.detailByArticleId(503L, author);
        assertNull(author.get("starProjects"));
        verify(projects, times(1)).projects();
    }

    @Test
    void inheritedColumnAccessShowsProjectsOnlyToNonMembers() {
        ColumnViewController controller = new ColumnViewController();
        setField(controller, "starProjectService", projects);
        setField(controller, "globalViewConfig", config);
        setField(controller, "columnService", mock(ColumnService.class));
        setField(controller, "commentReadService", mock(CommentReadService.class));
        when(projects.projects()).thenReturn(Collections.singletonMap("/what-is-paismart", "派聪明"));
        ColumnDTO column = new ColumnDTO();
        column.setColumnId(12L);
        column.setType(ColumnTypeEnum.STAR_READ.getType());
        ColumnArticleDO chapter = new ColumnArticleDO();
        chapter.setReadType(ColumnArticleReadEnum.COLUMN_TYPE.getRead());
        chapter.setSection(1);
        ArticleDTO chapterContent = article();
        chapterContent.setReadType(ArticleReadTypeEnum.NORMAL.getType());
        ExtendedModelMap guest = new ExtendedModelMap();
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(controller, "buildColumnArticleView",
                column, chapter, chapterContent, guest);
        assertEquals(Collections.singletonMap("/what-is-paismart", "派聪明"), guest.get("starProjects"));

        request.setUserId(2L);
        request.setUser(new BaseUserInfoDTO().setUserId(2L).setStarStatus(UserAIStatEnum.FORMAL));
        ExtendedModelMap member = new ExtendedModelMap();
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(controller, "buildColumnArticleView",
                column, chapter, chapterContent, member);
        assertNull(member.get("starProjects"));
        verify(projects, times(1)).projects();
    }
}
