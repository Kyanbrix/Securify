package com.github.kyanbrix.restapi.controllers;

import com.github.kyanbrix.restapi.service.TurnstileService;
import com.github.kyanbrix.restapi.utils.Constant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** The device ID sent with the login request must survive to the OAuth callback via the session. */
class DiscordAuthControllerLoginTest {

    private MockMvc mvc;
    private TurnstileService turnstile;

    @BeforeEach
    void setUp() {
        DiscordAuthController controller = new DiscordAuthController();
        turnstile = mock(TurnstileService.class);
        ReflectionTestUtils.setField(controller, "turnstileService", turnstile);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void loginStoresVisitorIdInSession() throws Exception {
        when(turnstile.verify(any(), any())).thenReturn(true);
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get("/auth/discord/login").param("cf-token", "t").param("fp", "abc123").session(session))
                .andExpect(redirectedUrl(Constant.REDIRECT_URI));

        assertThat(session.getAttribute("fp")).isEqualTo("abc123");
    }

    @Test
    void loginWithoutVisitorIdClearsOldOne() throws Exception {
        when(turnstile.verify(any(), any())).thenReturn(true);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("fp", "stale");

        mvc.perform(get("/auth/discord/login").param("cf-token", "t").session(session))
                .andExpect(redirectedUrl(Constant.REDIRECT_URI));

        assertThat(session.getAttribute("fp")).isNull();
    }

    @Test
    void loginStoresSanitizedSpecsInSession() throws Exception {
        when(turnstile.verify(any(), any())).thenReturn(true);
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get("/auth/discord/login").param("cf-token", "t").param("fp", "abc123")
                        .param("specs", "{\"os\":\"Linux\",\"evil\":\"x\"}").session(session))
                .andExpect(redirectedUrl(Constant.REDIRECT_URI));

        assertThat((String) session.getAttribute("specs")).contains("\"os\":\"Linux\"").doesNotContain("evil");
    }

    @Test
    void loginWithoutSpecsClearsOldOne() throws Exception {
        when(turnstile.verify(any(), any())).thenReturn(true);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("specs", "stale");

        mvc.perform(get("/auth/discord/login").param("cf-token", "t").session(session))
                .andExpect(redirectedUrl(Constant.REDIRECT_URI));

        assertThat(session.getAttribute("specs")).isNull();
    }

    @Test
    void failedTurnstileDoesNotStoreVisitorId() throws Exception {
        when(turnstile.verify(any(), any())).thenReturn(false);
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get("/auth/discord/login").param("cf-token", "bad").param("fp", "abc123").session(session))
                .andExpect(redirectedUrl("/verify?error=turnstile_failed"));

        assertThat(session.getAttribute("fp")).isNull();
    }
}
