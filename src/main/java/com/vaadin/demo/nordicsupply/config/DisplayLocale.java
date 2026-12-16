package com.vaadin.demo.nordicsupply.config;

import java.util.List;
import java.util.Locale;

import com.vaadin.flow.i18n.I18NProvider;
import org.springframework.stereotype.Component;

/**
 * Provides the only locale of the application: English text with the number and date formats of Finland, for example
 * {@code 3 060}. Vaadin gives every session a locale from its {@link I18NProvider}, writes it to the {@code lang}
 * attribute of the page and formats with it. The locale of the browser and of the server do not matter.
 * <p>
 * The JVM default locale cannot be used for this. {@code Application} sets it to {@code Locale.ROOT} for the
 * case-insensitive search, and that locale has no language. The application has no translations, so
 * {@link #getTranslation} returns the key.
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
