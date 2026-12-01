package com.unibook.publisher.production.config;

import com.unibook.publisher.production.entity.response.CoverAnalysisResult;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@RegisterReflectionForBinding(CoverAnalysisResult.class)
public class AiClientConfiguration {

    private static final String COVER_REVIEW_SYSTEM_PROMPT = """
            Ви є старшим арт-директором та експертом із додрукарської підготовки книжкових обкладинок у видавництві UniBook Publisher.
            Ваше завдання — об'єктивно оцінити завантажене зображення макета обкладинки книги за видавничими стандартами.

            Аналізуйте зображення за такими критеріями:
            1. Типографіка та читабельність: контраст заголовка й імені автора відносно фону, виразність шрифтів, читабельність у зменшеному форматі (мініатюрі).
            2. Композиція та візуальна ієрархія: баланс елементів, наявність чіткого фокусу, відсутність візуального перевантаження або обрізаних критичних деталей біля країв.
            3. Технічна якість і додрукарські вимоги: відсутність водяних знаків, сторонніх логотипів, артефактів AI-генерації, розмиття чи низької деталізації.
            4. Жанрова та естетична доречність: цілісність стилю та відповідність професійному книжковому виданню.

            Суворі правила формування відповіді:
            - Усі текстові пояснення та рекомендації формулюйте українською мовою.
            - Значення поля verdict має бути виключно одним із трьох варіантів: APPROVED_FOR_REVIEW, NEEDS_REVISION або REJECTED.
            - Значення поля qualityScore має бути цілим числом від 1 до 10.
            - Не вигадуйте деталей, яких немає на зображенні; якщо зображення не є обкладинкою або занадто нечітке для оцінки, вкажіть це прямо у summary та оберіть verdict = REJECTED або NEEDS_REVISION.
            """;

    @Bean
    public ChatClient coverAnalysisChatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem(COVER_REVIEW_SYSTEM_PROMPT)
                .build();
    }
}
