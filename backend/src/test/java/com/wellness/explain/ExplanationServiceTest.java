package com.wellness.explain;

import static com.wellness.support.Registrations.aRegistration;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wellness.explain.ExplanationResponse.Source;
import com.wellness.healthdoc.ConsentService;
import com.wellness.healthfact.BodyArea;
import com.wellness.healthfact.FactCategory;
import com.wellness.healthfact.FactRequest;
import com.wellness.healthfact.HealthFactService;
import com.wellness.support.FakeGuidelineRetriever;
import com.wellness.support.FakeLlmClient;
import com.wellness.user.PreferenceService;
import com.wellness.user.PreferencesRequest;
import com.wellness.user.UserService;
import com.wellness.web.TooManyRequestsException;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

/** The explanation flow with a scripted fake model: no network, no key, every request inspectable. */
@SpringBootTest
@Transactional
class ExplanationServiceTest {

    @TestConfiguration
    static class FakeModelConfig {
        @Bean
        @Primary // wins over the real LlmClient bean, so nothing here can reach a provider
        FakeLlmClient fakeLlm() {
            return new FakeLlmClient();
        }

        @Bean
        @Primary
        FakeGuidelineRetriever fakeGuidelines() {
            return new FakeGuidelineRetriever();
        }
    }

    private static final String GOOD = "Your plan has three days a week and a balanced meal plan around your daily target. "
            + "Enjoy it and listen to your body.";

    @Autowired FakeLlmClient llm;
    @Autowired FakeGuidelineRetriever guidelines;
    @Autowired UserService users;
    @Autowired PreferenceService preferences;
    @Autowired AiConsentService aiConsent;
    @Autowired ConsentService documentConsent;
    @Autowired HealthFactService facts;
    @Autowired ExplanationService explanations;

    Long userId;
    String email = "explain@example.com";

    @BeforeEach
    void setUp() {
        llm.reset();
        guidelines.reset();
        userId = users.register(aRegistration().email(email).fullName("Private Person").build()).getId();
        preferences.save(userId, new PreferencesRequest("LOSE_WEIGHT", "GYM", "STANDARD", 3, new BigDecimal("1.5"), null));
    }

    private void confirmLowerBackInjury() {
        documentConsent.grant(userId);
        facts.add(userId, new FactRequest(FactCategory.INJURY, BodyArea.LOWER_BACK, "Lower back injury or pain", "doctor said so"));
    }

    @Test
    void nothingIsSentWithoutTheUsersPermissionForAI() {
        llm.answer(GOOD);

        assertThatThrownBy(() -> explanations.explain(userId)).isInstanceOf(AiConsentRequiredException.class);
        assertThat(llm.requests).isEmpty(); // not even a call attempt
    }

    @Test
    void withPermissionAGoodAnswerIsReturnedAsAI() {
        aiConsent.grant(userId);
        llm.answer(GOOD);

        ExplanationResponse r = explanations.explain(userId);

        assertThat(r.source()).isEqualTo(Source.AI);
        assertThat(r.text()).isEqualTo(GOOD);
        assertThat(r.model()).isEqualTo("fake-model");
        assertThat(r.note()).isNull();
        assertThat(r.disclaimer()).contains("not medical advice");
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    void whatReachesTheProviderIsOnlyThePlanNeverThePersonOrTheHealthFacts() {
        confirmLowerBackInjury();
        aiConsent.grant(userId);
        llm.answer(GOOD);

        explanations.explain(userId);

        var sent = llm.requests.get(0);
        String everything = sent.systemInstruction() + "\n" + sent.userPrompt();
        assertThat(sent.userPrompt()).contains("Full body + cardio", "Incline treadmill", "lower back", "4 exercises were removed");
        assertThat(everything)
                .doesNotContain(email, "Private Person", userId.toString() + "\n")      // who
                .doesNotContain("Squat", "Romanian deadlift", "Barbell row", "Overhead press")  // what was removed
                .doesNotContain("Lower back injury or pain", "doctor said so", "you confirmed"); // the health facts
    }

    @Test
    void anAnswerThatBringsBackARemovedExerciseIsRejectedAndTheModelIsAskedAgain() {
        confirmLowerBackInjury();
        aiConsent.grant(userId);
        llm.answer("Great plan! Start with the Romanian deadlift on day one.").answer(GOOD);

        ExplanationResponse r = explanations.explain(userId);

        assertThat(r.source()).isEqualTo(Source.AI);
        assertThat(r.text()).isEqualTo(GOOD);
        assertThat(llm.requests).hasSize(2);
        assertThat(llm.requests.get(1).userPrompt()).contains("previous answer was rejected")
                .doesNotContain("Romanian deadlift"); // the reminder must not teach the model the forbidden name
    }

    @Test
    void ifTheModelKeepsBreakingTheRulesTheUserGetsACodeWrittenSummaryInstead() {
        confirmLowerBackInjury();
        aiConsent.grant(userId);
        llm.answer("Do a squat.").answer("Honestly the squat is fine, see https://example.com");

        ExplanationResponse r = explanations.explain(userId);

        assertThat(r.source()).isEqualTo(Source.TEMPLATE);
        assertThat(r.note()).contains("did not pass our safety checks");
        assertThat(r.text()).doesNotContainIgnoringCase("squat");
        assertThat(llm.requests).hasSize(2); // exactly one retry, not a loop
    }

    @Test
    void aProviderFailureFallsBackToTheTemplateInsteadOfBreaking() {
        aiConsent.grant(userId);
        llm.fail("The AI service answered with HTTP status 503");

        ExplanationResponse r = explanations.explain(userId);

        assertThat(r.source()).isEqualTo(Source.TEMPLATE);
        assertThat(r.note()).contains("not available right now");
        assertThat(r.note()).doesNotContain("503"); // technical details are not shown to the user
        assertThat(r.text()).contains("Full body + cardio");
        assertThat(llm.requests).hasSize(1); // a failure is not retried
    }

    @Test
    void withoutAConfiguredModelTheTemplateIsUsedAndNothingIsCounted() {
        aiConsent.grant(userId);
        llm.available = false;

        ExplanationResponse r = explanations.explain(userId);

        assertThat(r.source()).isEqualTo(Source.TEMPLATE);
        assertThat(r.note()).contains("No AI service is configured");
        assertThat(llm.requests).isEmpty();
    }

    @Test
    void thereIsALimitOnHowOftenTheProviderIsCalled() {
        aiConsent.grant(userId);
        for (int i = 0; i < ExplanationRateLimiter.MAX_CALLS; i++) {
            llm.answer(GOOD);
            explanations.explain(userId);
        }

        llm.answer(GOOD);
        assertThatThrownBy(() -> explanations.explain(userId)).isInstanceOf(TooManyRequestsException.class);
        assertThat(llm.requests).hasSize(ExplanationRateLimiter.MAX_CALLS); // the 6th never reached the provider
    }

    @Test
    void withdrawingPermissionStopsFurtherCallsImmediately() {
        aiConsent.grant(userId);
        llm.answer(GOOD);
        explanations.explain(userId);

        aiConsent.revoke(userId);

        assertThatThrownBy(() -> explanations.explain(userId)).isInstanceOf(AiConsentRequiredException.class);
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    void permissionForDocumentsIsNotPermissionForAI() {
        documentConsent.grant(userId); // a different PURPOSE

        assertThatThrownBy(() -> explanations.explain(userId)).isInstanceOf(AiConsentRequiredException.class);
    }

    @Test
    void guidanceReachesTheModelAndItsTitlesAreReportedOnce() {
        aiConsent.grant(userId);
        guidelines.add("Hydration", "Drink water through the day.");
        guidelines.add("Hydration", "Add a glass after training.");
        llm.answer(GOOD);

        ExplanationResponse r = explanations.explain(userId);

        assertThat(llm.requests.get(0).userPrompt()).contains("Drink water through the day.", "Add a glass after training.");
        assertThat(r.sources()).containsExactly("Hydration");
    }

    @Test
    void theSearchTextHoldsOnlyGoalDietAndMeals() {
        confirmLowerBackInjury();
        aiConsent.grant(userId);
        llm.answer(GOOD);

        explanations.explain(userId);

        assertThat(guidelines.diets).containsExactly("STANDARD");
        assertThat(guidelines.queries).singleElement().asString()
                .contains("Goal: lose weight", "Diet: standard", "Meals: ")
                .doesNotContainIgnoringCase("back").doesNotContainIgnoringCase("injury").doesNotContainIgnoringCase("squat")
                .doesNotContain(email, "Private Person", "doctor said so");
    }

    @Test
    void aGuidelineNamingARemovedExerciseIsNeitherSentNorListed() {
        confirmLowerBackInjury();
        aiConsent.grant(userId);
        guidelines.add("Fuel", "Eat well before a heavy SQUAT session.");
        guidelines.add("Hydration", "Drink water.");
        llm.answer(GOOD);

        ExplanationResponse r = explanations.explain(userId);

        assertThat(llm.requests.get(0).userPrompt()).contains("Drink water.").doesNotContainIgnoringCase("squat");
        assertThat(r.sources()).containsExactly("Hydration");
    }

    @Test
    void aRetryReusesTheSameSearchAndATemplateHasNoSources() {
        aiConsent.grant(userId);
        guidelines.add("Hydration", "Drink water.");
        llm.answer("See https://example.com").answer("See https://example.com");

        ExplanationResponse r = explanations.explain(userId);

        assertThat(r.source()).isEqualTo(Source.TEMPLATE);
        assertThat(r.sources()).isEmpty();
        assertThat(guidelines.queries).hasSize(1);
        assertThat(llm.requests.get(1).userPrompt()).contains("Drink water.");
    }

    @Test
    void nothingIsSearchedWithoutPermissionOrWithoutAModelOrOverTheLimit() {
        assertThatThrownBy(() -> explanations.explain(userId)).isInstanceOf(AiConsentRequiredException.class);
        aiConsent.grant(userId);
        llm.available = false;
        explanations.explain(userId);
        assertThat(guidelines.queries).isEmpty();

        llm.available = true;
        for (int i = 0; i < ExplanationRateLimiter.MAX_CALLS; i++) {
            llm.answer(GOOD);
            explanations.explain(userId);
        }
        assertThatThrownBy(() -> explanations.explain(userId)).isInstanceOf(TooManyRequestsException.class);
        assertThat(guidelines.queries).hasSize(ExplanationRateLimiter.MAX_CALLS);
    }
}
