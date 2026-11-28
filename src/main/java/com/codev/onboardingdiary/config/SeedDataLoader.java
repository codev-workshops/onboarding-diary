package com.codev.onboardingdiary.config;

import com.codev.onboardingdiary.feedback.FeedbackNote;
import com.codev.onboardingdiary.feedback.FeedbackNoteRepository;
import com.codev.onboardingdiary.feedback.FeedbackSentiment;
import com.codev.onboardingdiary.feedback.FeedbackSource;
import com.codev.onboardingdiary.issue.Issue;
import com.codev.onboardingdiary.issue.IssueCategory;
import com.codev.onboardingdiary.issue.IssueRepository;
import com.codev.onboardingdiary.issue.IssueSeverity;
import com.codev.onboardingdiary.issue.IssueStatus;
import com.codev.onboardingdiary.note.GeneralNote;
import com.codev.onboardingdiary.note.GeneralNoteRepository;
import com.codev.onboardingdiary.task.Task;
import com.codev.onboardingdiary.task.TaskPriority;
import com.codev.onboardingdiary.task.TaskRepository;
import com.codev.onboardingdiary.task.TaskStatus;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Inserts demo users and realistic diary entries on first start (only when the users table is empty). */
@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true", matchIfMissing = true)
public class SeedDataLoader implements ApplicationRunner {

    public static final String DEMO_PASSWORD = "Password123";
    private static final Logger log = LoggerFactory.getLogger(SeedDataLoader.class);

    private final UserRepository users;
    private final TaskRepository tasks;
    private final IssueRepository issues;
    private final FeedbackNoteRepository feedback;
    private final GeneralNoteRepository notes;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private LocalDate today;

    public SeedDataLoader(UserRepository users, TaskRepository tasks, IssueRepository issues,
                          FeedbackNoteRepository feedback, GeneralNoteRepository notes, PasswordEncoder encoder,
                          Clock clock) {
        this.users = users;
        this.tasks = tasks;
        this.issues = issues;
        this.feedback = feedback;
        this.notes = notes;
        this.encoder = encoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        today = LocalDate.now(clock);
        String hash = encoder.encode(DEMO_PASSWORD);
        user("admin", "Priya Sharma", Role.ADMIN, "HR Operations Lead", "People Operations", null, null, hash);
        User rahul = user("rahul", "Rahul Mehta", Role.MANAGER, "Engineering Manager", "Engineering", null, null, hash);
        User sarah = user("sarah", "Sarah Collins", Role.MANAGER, "QA Manager", "Quality", null, null, hash);
        User ananya = user("ananya", "Ananya Iyer", Role.NEW_RECRUIT, "Software Engineer I", "Engineering",
                today.minusDays(18), rahul, hash);
        User daniel = user("daniel", "Daniel Brooks", Role.NEW_RECRUIT, "Data Engineer", "Engineering",
                today.minusDays(11), rahul, hash);
        User meera = user("meera", "Meera Nair", Role.NEW_RECRUIT, "QA Engineer", "Quality", today.minusDays(25),
                sarah, hash);
        seedAnanya(ananya, rahul);
        seedDaniel(daniel, rahul);
        seedMeera(meera, sarah);
        log.info("Seeded demo data: 6 users (see README for the demo password)");
    }

    private void seedAnanya(User r, User manager) {
        task(r, 18, "Set up laptop & SSO", "Collected laptop, enrolled in SSO and MFA, installed VPN client.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 120, "setup,it");
        task(r, 17, "Complete security awareness training", "Mandatory modules: phishing, data handling, secure coding.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 90, "training,security");
        task(r, 16, "Set up local dev environment", "Installed JDK 21, IntelliJ, Docker; cloned the core repos.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 180, "setup,tooling");
        task(r, 15, "Read architecture overview docs", "Service map, deployment pipeline and data flow diagrams.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 150, "learning,architecture");
        task(r, 11, "First PR: fix typo in README", "Small change to learn the PR and code review workflow.",
                TaskStatus.COMPLETED, TaskPriority.LOW, 45, "first-pr,git");
        task(r, 8, "Shadow on-call rotation", "Shadowed Sam during on-call; observed two incident triages.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 240, "on-call,learning");
        task(r, 4, "Write integration test for payments API", "Cover refund flow with Testcontainers.",
                TaskStatus.IN_PROGRESS, TaskPriority.HIGH, 200, "testing,payments");
        task(r, 2, "Pair with mentor on feature flag service", "Walkthrough of the flag evaluation code path.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 90, "pairing,mentor");
        task(r, 1, "Refactor payment validation helper", "Blocked until the payments API contract is finalised.",
                TaskStatus.BLOCKED, TaskPriority.MEDIUM, 30, "payments,refactoring");
        task(r, 0, "Prepare demo for team sync", "Short demo of the new integration tests.",
                TaskStatus.IN_PROGRESS, TaskPriority.MEDIUM, null, "demo");
        task(r, -3, "Plan 30-day check-in with manager", "Draft goals and questions for the check-in.",
                TaskStatus.PLANNED, TaskPriority.LOW, null, "check-in");

        issue(r, 16, "No access to staging Kubernetes cluster", "kubectl returns Forbidden for the staging namespace.",
                IssueCategory.ACCESS, IssueSeverity.HIGH, IssueStatus.RESOLVED,
                "Platform team added me to the dev-staging group.", "k8s,access");
        issue(r, 9, "Flaky integration test suite on CI", "OrderServiceIT fails roughly one run in five.",
                IssueCategory.TOOLING, IssueSeverity.MEDIUM, IssueStatus.OPEN, null, "ci,testing");
        issue(r, 3, "Unclear ownership of payments API docs", "Not sure who approves changes to the API contract.",
                IssueCategory.PROCESS, IssueSeverity.LOW, IssueStatus.IN_PROGRESS, null, "payments,docs");

        feedback(r, r, 14, FeedbackSource.SELF_REFLECTION, null, FeedbackSentiment.POSITIVE,
                "First week went well. I should ask questions earlier instead of getting stuck alone.", "reflection");
        feedback(r, r, 10, FeedbackSource.PEER, "Sam (code review)", FeedbackSentiment.CONSTRUCTIVE,
                "Split large PRs into smaller, focused ones so reviews are faster.", "code-review");
        feedback(r, manager, 7, FeedbackSource.MANAGER, null, FeedbackSentiment.POSITIVE,
                "Great first PR and very clear commit messages. Keep it up!", "first-pr");
        feedback(r, r, 2, FeedbackSource.MENTOR, "Lena (mentor)", FeedbackSentiment.NEUTRAL,
                "Spend some time reading the feature flag service before changing it.", "mentor");

        note(r, 17, "Team acronyms", "SLO – Service Level Objective\nRFC – Request for Comments\nPIR – Post-Incident Review",
                true, "glossary");
        note(r, 12, "People to meet in my first month", "Lena (mentor)\nSam (payments lead)\nOmar (platform team)",
                false, "people");
        note(r, 5, "Useful links", "Runbook index: wiki/runbooks\nDeployment dashboard: deploy.internal", false,
                "links");
    }

    private void seedDaniel(User r, User manager) {
        task(r, 11, "Laptop setup and account provisioning", "Laptop, SSO, MFA and Slack set up.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 150, "setup,it");
        task(r, 10, "Complete data privacy training", "GDPR and internal data classification modules.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 120, "training,privacy");
        task(r, 9, "Tour of the data warehouse", "Walkthrough of the main schemas and naming conventions.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 90, "warehouse,learning");
        task(r, 7, "Install dbt and run models locally", "dbt project builds locally against the dev warehouse.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 210, "dbt,tooling");
        task(r, 5, "Document the orders ETL pipeline", "Diagram and README for the nightly orders job.",
                TaskStatus.IN_PROGRESS, TaskPriority.MEDIUM, 180, "etl,docs");
        task(r, 4, "Fix null handling in customer dimension", "Blocked on production read access.",
                TaskStatus.BLOCKED, TaskPriority.HIGH, 60, "etl,bugfix");
        task(r, 3, "Add data quality checks to orders model", "Uniqueness and not-null tests in dbt.",
                TaskStatus.IN_PROGRESS, TaskPriority.MEDIUM, 120, "dbt,quality");
        task(r, 2, "Attend analytics guild meeting", "Monthly guild; intro to the metrics layer.",
                TaskStatus.COMPLETED, TaskPriority.LOW, 60, "community");
        task(r, -2, "Present ETL documentation to the team", "Ten-minute walkthrough at team sync.",
                TaskStatus.PLANNED, TaskPriority.MEDIUM, null, "etl,demo");

        issue(r, 10, "No access to Jira project", "Cannot see the DATA board.", IssueCategory.ACCESS,
                IssueSeverity.HIGH, IssueStatus.RESOLVED, "Admin added me to the data-team Jira group.", "jira,access");
        issue(r, 6, "Unfamiliar with Airflow DAG conventions", "Not sure how DAGs are structured and reviewed.",
                IssueCategory.KNOWLEDGE_GAP, IssueSeverity.MEDIUM, IssueStatus.IN_PROGRESS, null, "airflow");
        issue(r, 4, "Production warehouse read access not granted", "Access request pending for 4 days; blocking the "
                + "customer dimension fix.", IssueCategory.ACCESS, IssueSeverity.CRITICAL, IssueStatus.OPEN, null,
                "access,warehouse");
        issue(r, 1, "Local dbt runs are very slow", "Full refresh takes over 20 minutes.", IssueCategory.ENVIRONMENT,
                IssueSeverity.LOW, IssueStatus.OPEN, null, "dbt,performance");

        feedback(r, r, 8, FeedbackSource.SELF_REFLECTION, null, FeedbackSentiment.NEUTRAL,
                "Lots to absorb. Writing things down in notes is helping.", "reflection");
        feedback(r, manager, 5, FeedbackSource.MANAGER, null, FeedbackSentiment.CONSTRUCTIVE,
                "Escalate access blockers after one day rather than waiting.", "access");
        feedback(r, r, 3, FeedbackSource.PEER, "Priya (analytics)", FeedbackSentiment.POSITIVE,
                "The ETL diagram you drew made the pipeline much easier to understand.", "docs");

        note(r, 9, "Warehouse naming conventions", "stg_ = staging\nint_ = intermediate\nfct_/dim_ = marts", true,
                "warehouse,glossary");
        note(r, 6, "Questions for next 1:1", "How are on-call duties split?\nWhich dashboards matter most?", false,
                "one-on-one");
    }

    private void seedMeera(User r, User manager) {
        task(r, 25, "Onboarding orientation", "Company overview, values and benefits session.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 180, "orientation");
        task(r, 24, "Set up test devices and emulators", "Android emulator, iOS simulator and BrowserStack account.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 200, "setup,mobile");
        task(r, 22, "Learn the test case management tool", "Created first test suite in TestRail.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 90, "testrail,tooling");
        task(r, 18, "Execute regression suite for release 4.2", "Ran 120 manual cases; logged 3 defects.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 420, "regression,release");
        task(r, 14, "Write Playwright smoke test for login", "First automated test merged.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 240, "automation,playwright");
        task(r, 10, "Review accessibility checklist", "WCAG 2.1 AA checklist for the web app.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 120, "accessibility");
        task(r, 7, "Automate checkout happy path", "Playwright test for guest checkout.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 300, "automation,checkout");
        task(r, 5, "Exploratory testing of search feature", "Session-based testing; notes in TestRail.",
                TaskStatus.COMPLETED, TaskPriority.MEDIUM, 150, "exploratory,search");
        task(r, 3, "Add visual regression snapshots", "Percy snapshots for the main pages.",
                TaskStatus.IN_PROGRESS, TaskPriority.MEDIUM, 180, "automation,visual");
        task(r, 1, "Triage defects from nightly run", "Grouped failures by root cause.",
                TaskStatus.COMPLETED, TaskPriority.HIGH, 90, "triage");
        task(r, 0, "Pair with developer on flaky checkout test", "Investigate timing issue.",
                TaskStatus.IN_PROGRESS, TaskPriority.HIGH, 60, "automation,pairing");

        issue(r, 23, "BrowserStack licence not assigned", "Cannot start sessions.", IssueCategory.ACCESS,
                IssueSeverity.MEDIUM, IssueStatus.RESOLVED, "IT assigned a licence seat.", "browserstack");
        issue(r, 12, "Test environment data resets nightly", "Test accounts disappear every morning.",
                IssueCategory.ENVIRONMENT, IssueSeverity.HIGH, IssueStatus.RESOLVED,
                "Created seeded accounts that survive the nightly reset.", "test-data");
        issue(r, 6, "Checkout test flaky on CI", "Payment iframe sometimes loads slowly.", IssueCategory.TOOLING,
                IssueSeverity.MEDIUM, IssueStatus.IN_PROGRESS, null, "flaky,checkout");
        issue(r, 2, "Unclear release sign-off process", "Who signs off when QA and product disagree?",
                IssueCategory.PROCESS, IssueSeverity.LOW, IssueStatus.OPEN, null, "release");

        feedback(r, manager, 17, FeedbackSource.MANAGER, null, FeedbackSentiment.POSITIVE,
                "Thorough regression run with well-written defect reports.", "release");
        feedback(r, r, 13, FeedbackSource.SELF_REFLECTION, null, FeedbackSentiment.POSITIVE,
                "Getting my first automated test merged felt great.", "reflection,automation");
        feedback(r, r, 6, FeedbackSource.PEER, "Arjun (frontend)", FeedbackSentiment.CONSTRUCTIVE,
                "Use data-testid selectors instead of CSS classes to make tests less brittle.", "automation");
        feedback(r, manager, 2, FeedbackSource.MANAGER, null, FeedbackSentiment.NEUTRAL,
                "Let's agree on your automation goals for the next 30 days at our check-in.", "check-in");

        note(r, 24, "Testing pyramid notes", "Unit > integration > E2E. Keep E2E for critical journeys only.", true,
                "testing,learning");
        note(r, 15, "Release calendar", "Code freeze Tuesdays, release Thursdays.", false, "release");
        note(r, 8, "Playwright tips", "Use test.step for readable traces.\nPrefer getByRole locators.", false,
                "playwright,tips");
    }

    private User user(String username, String fullName, Role role, String title, String dept, LocalDate start,
                      User manager, String hash) {
        User u = new User(username, username + "@example.com", hash, fullName, role);
        u.setJobTitle(title);
        u.setDepartment(dept);
        u.setStartDate(start);
        u.setManager(manager);
        return users.save(u);
    }

    private void task(User r, int daysAgo, String title, String desc, TaskStatus status, TaskPriority priority,
                      Integer minutes, String tags) {
        Task t = new Task();
        t.setRecruit(r);
        t.setTitle(title);
        t.setDescription(desc);
        t.setTaskDate(today.minusDays(daysAgo));
        t.setPriority(priority);
        t.changeStatus(status);
        t.setTimeSpentMinutes(minutes);
        t.setTags(tags);
        tasks.save(t);
    }

    private void issue(User r, int daysAgo, String title, String desc, IssueCategory category, IssueSeverity severity,
                       IssueStatus status, String resolution, String tags) {
        Issue i = new Issue();
        i.setRecruit(r);
        i.setTitle(title);
        i.setDescription(desc);
        i.setIssueDate(today.minusDays(daysAgo));
        i.setCategory(category);
        i.setSeverity(severity);
        i.setResolution(resolution);
        i.changeStatus(status);
        i.setTags(tags);
        issues.save(i);
    }

    private void feedback(User r, User author, int daysAgo, FeedbackSource source, String givenBy,
                          FeedbackSentiment sentiment, String content, String tags) {
        FeedbackNote f = new FeedbackNote();
        f.setRecruit(r);
        f.setAuthor(author);
        f.setFeedbackDate(today.minusDays(daysAgo));
        f.setSource(source);
        f.setGivenBy(givenBy);
        f.setSentiment(sentiment);
        f.setContent(content);
        f.setTags(tags);
        feedback.save(f);
    }

    private void note(User r, int daysAgo, String title, String content, boolean pinned, String tags) {
        GeneralNote n = new GeneralNote();
        n.setRecruit(r);
        n.setTitle(title);
        n.setContent(content);
        n.setNoteDate(today.minusDays(daysAgo));
        n.setPinned(pinned);
        n.setTags(tags);
        notes.save(n);
    }
}
