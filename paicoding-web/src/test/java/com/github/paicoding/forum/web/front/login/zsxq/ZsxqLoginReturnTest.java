package com.github.paicoding.forum.web.front.login.zsxq;

import com.github.paicoding.forum.api.model.context.ReqInfoContext;
import com.github.paicoding.forum.api.model.exception.ForumException;
import com.github.paicoding.forum.api.model.vo.user.UserZsxqLoginReq;
import com.github.paicoding.forum.api.model.vo.user.dto.BaseUserInfoDTO;
import com.github.paicoding.forum.service.user.service.LoginService;
import com.github.paicoding.forum.service.user.service.UserService;
import com.github.paicoding.forum.service.user.service.UserTransferService;
import com.github.paicoding.forum.web.front.login.pwd.LoginRestController;
import com.github.paicoding.forum.web.front.login.zsxq.config.ZsxqProperties;
import com.github.paicoding.forum.web.front.login.zsxq.controller.ZsxqLoginController;
import com.github.paicoding.forum.web.front.login.zsxq.helper.ZsxqHelper;
import com.github.paicoding.forum.web.front.login.zsxq.vo.ZsxqLoginVo;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ZsxqLoginReturnTest {
    private final LoginRestController entry = new LoginRestController();
    private final ZsxqLoginController callback = new ZsxqLoginController();
    private final LoginService login = mock(LoginService.class);
    private final UserService users = mock(UserService.class);
    private final UserTransferService transfers = mock(UserTransferService.class);
    private final Map<String, String> cache = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> cache.put(call.getArgument(0), call.getArgument(1)))
                .when(values).set(anyString(), anyString(), eq(Duration.ofMinutes(10)));
        when(values.get(anyString())).thenAnswer(call -> cache.get(call.getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(call -> cache.remove(call.getArgument(0)) != null);

        ZsxqProperties properties = new ZsxqProperties();
        properties.setApi("https://auth.example.com/authorize");
        properties.setRedirectUrl("https://paicoding.com/login/zsxq/callback");
        properties.setSecret("test-secret");
        ZsxqHelper helper = new ZsxqHelper();
        ReflectionTestUtils.setField(helper, "redisTemplate", redis);
        ReflectionTestUtils.setField(helper, "zsxqProperties", properties);
        ReflectionTestUtils.setField(entry, "zsxqHelper", helper);
        ReflectionTestUtils.setField(callback, "zsxqHelper", helper);
        ReflectionTestUtils.setField(callback, "loginService", login);
        ReflectionTestUtils.setField(callback, "userService", users);
        ReflectionTestUtils.setField(callback, "userTransferService", transfers);
        when(login.loginByZsxq(any())).thenReturn("test-session");
        ReqInfoContext.addReqInfo(new ReqInfoContext.ReqInfo());
    }

    @AfterEach
    void clear() {
        ReqInfoContext.clear();
    }

    private String start(String path) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        entry.redirectToZsxq(path, response);
        return UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build().getQueryParams().getFirst("extra");
    }

    private ZsxqLoginVo signed(String extra) {
        ZsxqLoginVo vo = new ZsxqLoginVo();
        vo.setExtra(extra);
        vo.setExpire_time(1900000000L);
        vo.setUser_number("12345");
        vo.setSignature(DigestUtils.sha1Hex("expire_time=1900000000&extra=" + extra + "&user_number=12345&secret=test-secret"));
        return vo;
    }

    private MockHttpServletResponse finish(String extra) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        callback.callbackZsxq(signed(extra), response);
        return response;
    }

    @Test
    void signedLoginReturnsEachTabToItsOwnArticle() throws IOException {
        String path = "/paismart-interview-prediction";
        String other = "/column/paismart/24?edition=12&scope=current#bm25";
        String first = start(path);
        String second = start(other);
        assertNotEquals(first, second);
        assertEquals(other, finish(second).getRedirectedUrl());
        MockHttpServletResponse response = finish(first);
        assertEquals("test-session", response.getCookie(LoginService.SESSION_KEY).getValue());
        assertEquals(path, response.getRedirectedUrl());
        assertTrue(cache.isEmpty());
        assertEquals("/", finish(first).getRedirectedUrl());
    }

    @Test
    void rejectedSignatureDoesNotConsumeReturnAddress() throws IOException {
        ZsxqLoginVo vo = signed(start("/article/detail/123"));
        vo.setSignature("invalid");
        assertThrows(ForumException.class, () -> callback.callbackZsxq(vo, new MockHttpServletResponse()));
        verifyNoInteractions(login, users);
        assertEquals(1, cache.size());
    }

    @Test
    void onlyLocalReadingPathsAreStored() throws IOException {
        for (String path : new String[]{null, "https://example.com", "//example.com", "/\\example.com",
                "/%2fexample.com", "/login/zsxq", "/logout", "/a\r\nLocation: /b", "/login", "/column/../test"}) {
            assertEquals("login", start(path));
        }
        assertTrue(cache.isEmpty());
        assertEquals("/", finish("login").getRedirectedUrl());
    }

    @Test
    void loggedInBindingFromArticleReturnsThereAndMigrationKeepsItsDestination() throws IOException {
        ReqInfoContext.getReqInfo().setUser(new BaseUserInfoDTO());
        ReqInfoContext.getReqInfo().setUserId(42L);
        String path = "/paismart-interview-prediction";
        assertEquals(path, finish(start(path)).getRedirectedUrl());
        verify(users).bindUserInfo(argThat((UserZsxqLoginReq req) -> Boolean.FALSE.equals(req.getUpdateUserInfo())));
        assertEquals("/user/home?userId=42", finish("true").getRedirectedUrl());
        verify(users).bindUserInfo(argThat((UserZsxqLoginReq req) -> Boolean.TRUE.equals(req.getUpdateUserInfo())));
        assertEquals("/user/home?userId=42", finish(ZsxqHelper.EXTRA_TAG_USER_TRANSFER).getRedirectedUrl());
        verify(transfers).transferUser("12345");
    }
}
