package com.github.paicoding.forum.test.admin;

import com.github.paicoding.forum.api.model.context.ReqInfoContext;
import com.github.paicoding.forum.api.model.enums.RoleEnum;
import com.github.paicoding.forum.api.model.vo.constants.StatusEnum;
import com.github.paicoding.forum.api.model.vo.user.dto.BaseUserInfoDTO;
import com.github.paicoding.forum.core.permission.Permission;
import com.github.paicoding.forum.core.permission.UserRole;
import com.github.paicoding.forum.web.admin.rest.ArticleSettingRestController;
import com.github.paicoding.forum.web.admin.rest.CategorySettingRestController;
import com.github.paicoding.forum.web.admin.rest.ColumnSettingRestController;
import com.github.paicoding.forum.web.admin.rest.ConfigSettingrRestController;
import com.github.paicoding.forum.web.admin.rest.StatisticsSettingRestController;
import com.github.paicoding.forum.web.admin.rest.TagSettingRestController;
import com.github.paicoding.forum.web.hook.interceptor.GlobalViewInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证后台管理接口的方法级权限注解（#138）：
 * GlobalViewInterceptor 在方法未标注 @Permission 时会回落到类上的 LOGIN，
 * 导致普通登录用户可访问后台管理读接口。
 */
public class GlobalViewInterceptorAdminPermissionTest {

    private final GlobalViewInterceptor interceptor = new GlobalViewInterceptor();

    @AfterEach
    public void tearDown() {
        ReqInfoContext.clear();
    }

    private List<Method> adminOnlyMethods() {
        return Arrays.asList(
                method(ArticleSettingRestController.class, "list"),
                method(ArticleSettingRestController.class, "queryArticleList"),
                method(ArticleSettingRestController.class, "generateSeo"),
                method(ArticleSettingRestController.class, "generateSlug"),
                method(CategorySettingRestController.class, "list"),
                method(ColumnSettingRestController.class, "list"),
                method(ColumnSettingRestController.class, "listGroups"),
                method(ColumnSettingRestController.class, "listColumnArticle"),
                method(ColumnSettingRestController.class, "listColumnArticlesByGroup"),
                method(ColumnSettingRestController.class, "query"),
                method(ConfigSettingrRestController.class, "list"),
                method(StatisticsSettingRestController.class, "queryTotal"),
                method(StatisticsSettingRestController.class, "pvUvDayList"),
                method(StatisticsSettingRestController.class, "pvUvDayDownload2Excel"),
                method(TagSettingRestController.class, "list")
        );
    }

    private Method method(Class<?> clazz, String name) {
        for (Method m : clazz.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                return m;
            }
        }
        throw new IllegalStateException("method not found: " + clazz.getSimpleName() + "#" + name);
    }

    private HandlerMethod handler(Method method) {
        Object bean = org.springframework.beans.BeanUtils.instantiateClass(method.getDeclaringClass());
        return new HandlerMethod(bean, method);
    }

    private MockHttpServletRequest requestFor(Method method) {
        return new MockHttpServletRequest("POST", "/api/admin/" + method.getDeclaringClass().getSimpleName() + "/" + method.getName());
    }

    private void loginAs(String role) {
        ReqInfoContext.ReqInfo info = new ReqInfoContext.ReqInfo();
        info.setUserId(10001L);
        BaseUserInfoDTO user = new BaseUserInfoDTO();
        user.setRole(role);
        info.setUser(user);
        ReqInfoContext.addReqInfo(info);
    }

    @Test
    public void adminManagementMethodsShouldDeclareAdminPermission() {
        List<String> missing = new ArrayList<>();
        for (Method m : adminOnlyMethods()) {
            Permission permission = m.getAnnotation(Permission.class);
            if (permission == null || permission.role() != UserRole.ADMIN) {
                missing.add(m.getDeclaringClass().getSimpleName() + "#" + m.getName()
                        + " (declared=" + (permission == null ? "none" : permission.role()) + ")");
            }
        }
        assertTrue(missing.isEmpty(), "admin endpoints missing method-level ADMIN permission:\n" + String.join("\n", missing));
    }

    @Test
    public void normalUserShouldBeRejectedWith403OnAdminManagementMethods() throws Exception {
        loginAs(RoleEnum.NORMAL.name());
        List<String> leaked = new ArrayList<>();
        for (Method m : adminOnlyMethods()) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            boolean allowed = interceptor.preHandle(requestFor(m), response, handler(m));
            if (allowed || response.getStatus() != HttpStatus.FORBIDDEN.value()) {
                leaked.add(m.getDeclaringClass().getSimpleName() + "#" + m.getName()
                        + " (allowed=" + allowed + ", status=" + response.getStatus() + ")");
            }
        }
        assertTrue(leaked.isEmpty(), "normal user accessed admin-only endpoints:\n" + String.join("\n", leaked));
    }

    @Test
    public void anonymousUserShouldBeRejectedOnAdminManagementMethods() throws Exception {
        ReqInfoContext.clear();
        for (Method m : adminOnlyMethods()) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            boolean allowed = interceptor.preHandle(requestFor(m), response, handler(m));
            assertFalse(allowed, "anonymous user should be rejected: " + m.getName());
            assertTrue(response.getContentAsString().contains(String.valueOf(StatusEnum.FORBID_NOTLOGIN.getCode())),
                    "anonymous response should carry FORBID_NOTLOGIN code: " + response.getContentAsString());
        }
    }

    @Test
    public void adminAndOperatorShouldBeAllowedOnAdminManagementMethods() throws Exception {
        for (String role : Arrays.asList(RoleEnum.ADMIN.name(), RoleEnum.OPERATOR.name())) {
            loginAs(role);
            for (Method m : adminOnlyMethods()) {
                MockHttpServletResponse response = new MockHttpServletResponse();
                boolean allowed = interceptor.preHandle(requestFor(m), response, handler(m));
                assertTrue(allowed, role + " should be allowed: " + m.getName());
            }
        }
    }
}
