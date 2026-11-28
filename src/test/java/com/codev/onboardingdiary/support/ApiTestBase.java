package com.codev.onboardingdiary.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import com.codev.onboardingdiary.security.AppUserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

/** Full-stack MockMvc tests against the seeded in-memory database; each test rolls back. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class ApiTestBase {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper mapper;

    @Autowired
    protected UserRepository users;

    protected User user(String username) {
        return users.findByUsername(username).orElseThrow();
    }

    protected Long id(String username) {
        return user(username).getId();
    }

    protected MockHttpServletRequestBuilder as(String username, MockHttpServletRequestBuilder builder) {
        return builder.with(SecurityMockMvcRequestPostProcessors.user(new AppUserDetails(user(username)))).with(csrf());
    }

    protected MockHttpServletRequestBuilder get(String username, String url, Object... vars) {
        return as(username, MockMvcRequestBuilders.get(url, vars));
    }

    protected MockHttpServletRequestBuilder delete(String username, String url, Object... vars) {
        return as(username, MockMvcRequestBuilders.delete(url, vars));
    }

    protected MockHttpServletRequestBuilder post(String username, String url, Object body) throws Exception {
        return as(username, MockMvcRequestBuilders.post(url).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body)));
    }

    protected MockHttpServletRequestBuilder put(String username, String url, Object body) throws Exception {
        return as(username, MockMvcRequestBuilders.put(url).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body)));
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    protected static String today() {
        return LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
    }

    protected static String daysFromToday(int days) {
        return LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(days).toString();
    }
}
