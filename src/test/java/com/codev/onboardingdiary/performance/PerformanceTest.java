package com.codev.onboardingdiary.performance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.onboardingdiary.support.ApiTestBase;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** SQL statement budgets (no N+1) and latency budgets (< 250 ms median on the seed data) for hot endpoints. */
@Import(PerformanceTest.QueryCounting.class)
class PerformanceTest extends ApiTestBase {

    static final AtomicInteger QUERIES = new AtomicInteger();
    static final Duration LATENCY_BUDGET = Duration.ofMillis(250);

    @TestConfiguration
    static class QueryCounting {
        @Bean
        static BeanPostProcessor countingDataSource() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof DataSource ds && !(bean instanceof ProxyDataSource)) {
                        return ProxyDataSourceBuilder.create(ds).name("counting").listener(new QueryExecutionListener() {
                            @Override
                            public void beforeQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
                            }

                            @Override
                            public void afterQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
                                QUERIES.addAndGet(queryInfoList.size());
                            }
                        }).build();
                    }
                    return bean;
                }
            };
        }
    }

    private int queries(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isOk());
        QUERIES.set(0);
        mvc.perform(request).andExpect(status().isOk());
        return QUERIES.get();
    }

    private long medianMillis(MockHttpServletRequestBuilder request) throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(request).andExpect(status().isOk());
        }
        long[] runs = new long[7];
        for (int i = 0; i < runs.length; i++) {
            long start = System.nanoTime();
            mvc.perform(request).andExpect(status().isOk());
            runs[i] = (System.nanoTime() - start) / 1_000_000;
        }
        Arrays.sort(runs);
        return runs[runs.length / 2];
    }

    private void withinBudget(MockHttpServletRequestBuilder request, int maxQueries) throws Exception {
        assertThat(queries(request)).as("SQL statements").isLessThanOrEqualTo(maxQueries);
        assertThat(medianMillis(request)).as("median latency (ms)").isLessThan(LATENCY_BUDGET.toMillis());
    }

    @Test
    void dashboardsStayWithinBudget() throws Exception {
        withinBudget(get("ananya", "/api/dashboard"), 14);
        withinBudget(get("rahul", "/api/dashboard"), 14);
        withinBudget(get("admin", "/api/dashboard"), 14);
        withinBudget(get("rahul", "/api/manager/recruits"), 10);
    }

    @Test
    void searchStaysWithinBudget() throws Exception {
        withinBudget(get("ananya", "/api/search?q=payments"), 6);
        withinBudget(get("admin", "/api/search?tags=access&match=any&size=100"), 6);
        withinBudget(get("rahul", "/api/tags"), 6);
        mvc.perform(get("admin", "/api/search?size=100")).andExpect(jsonPath("$.results.length()")
                .value(org.hamcrest.Matchers.lessThanOrEqualTo(100)));
        mvc.perform(get("admin", "/api/search?size=101")).andExpect(status().isBadRequest());
    }

    @Test
    void analyticsStaysWithinBudget() throws Exception {
        withinBudget(get("ananya", "/api/analytics/recruits/" + id("ananya")), 12);
        withinBudget(get("rahul", "/api/analytics/team"), 12);
        withinBudget(get("admin", "/api/analytics/team?from=" + daysFromToday(-365) + "&to=" + today()), 12);
    }

    @Test
    void managerViewsDoNotIssueQueriesPerRecruit() throws Exception {
        int dashboard = queries(get("rahul", "/api/dashboard"));
        int team = queries(get("rahul", "/api/manager/recruits"));
        user("meera").setManager(user("rahul"));
        users.flush();
        mvc.perform(get("rahul", "/api/manager/recruits")).andExpect(jsonPath("$.length()").value(3));
        assertThat(queries(get("rahul", "/api/dashboard"))).isEqualTo(dashboard);
        assertThat(queries(get("rahul", "/api/manager/recruits"))).isEqualTo(team);
    }
}
