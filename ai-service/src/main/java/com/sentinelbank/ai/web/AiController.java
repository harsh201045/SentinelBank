package com.sentinelbank.ai.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sentinelbank.ai.config.QuestionLimit;
import com.sentinelbank.ai.incident.IncidentReport;
import com.sentinelbank.ai.incident.IncidentSummaries;
import com.sentinelbank.ai.incident.RiskExplainer;
import com.sentinelbank.ai.incident.RiskExplainer.RiskExplanation;
import com.sentinelbank.ai.search.LogQuestionService;
import com.sentinelbank.common.web.CurrentUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private static final String USERNAME = "^[a-z0-9._-]{1,80}$";

    public record Question(@NotBlank @Size(min = 5, max = 500) String question) {
    }

    private final LogQuestionService questions;
    private final IncidentSummaries summaries;
    private final RiskExplainer risks;
    private final QuestionLimit limit;

    public AiController(LogQuestionService questions, IncidentSummaries summaries, RiskExplainer risks, QuestionLimit limit) {
        this.questions = questions;
        this.summaries = summaries;
        this.risks = risks;
        this.limit = limit;
    }

    /** POST /api/ai/logs/ask  {"question": "Who accessed VIP accounts after 10 PM this week?"} */
    @PostMapping("/logs/ask")
    @PreAuthorize("hasAnyRole('SECURITY_ANALYST', 'AUDITOR', 'ADMIN')")
    public LogQuestionService.Answer ask(@Valid @RequestBody Question request) {
        String username = CurrentUser.usernameOrAnonymous();
        limit.check(username);
        return questions.ask(username, request.question());
    }

    /** Same roles as the incidents themselves. */
    @GetMapping("/incidents/{id}/summary")
    @PreAuthorize("hasAnyRole('SECURITY_ANALYST', 'ADMIN')")
    public IncidentReport summary(@PathVariable long id) {
        String username = CurrentUser.usernameOrAnonymous();
        limit.check(username);
        return summaries.get(username, id);
    }

    /** POST because every call uses up some of the AI limit. */
    @PostMapping("/employees/{username}/explain-risk")
    @PreAuthorize("hasAnyRole('SECURITY_ANALYST', 'ADMIN')")
    public RiskExplanation explainRisk(@PathVariable @Pattern(regexp = USERNAME) String username,
                                       JwtAuthenticationToken caller) {
        String analyst = CurrentUser.usernameOrAnonymous();
        limit.check(analyst);
        return risks.explain(analyst, caller.getToken().getTokenValue(), username);
    }
}
