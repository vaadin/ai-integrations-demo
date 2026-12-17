package com.vaadin.demo.nordicsupply.config;

import java.util.List;
import java.util.Locale;

import com.vaadin.flow.i18n.I18NProvider;
import org.springframework.stereotype.Component;

/**
 * Provides the only locale of the application, which is English text with the number and date formats of Finland. The
 * JVM default locale cannot be used for this, because {@code Application} sets it to {@code Locale.ROOT} for the
 * case-insensitive search.
 */
@Component
public class DisplayLocale implements I18NProvider {

    public static final Locale LOCALE = Locale.of("en", "FI");

    @Override
    public List<Locale> getProvidedLocales() {
        return List.of(LOCALE);
    }

    @Override
    public String getTranslation(String key, Locale locale, Object... params) {
        return key;
    }
}
