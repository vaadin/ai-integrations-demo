package com.vaadin.demo.nordicsupply;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import com.vaadin.flow.i18n.I18NProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Checks the locale settings that must not depend on the machine or the browser. */
@SpringBootTest
class ApplicationTest {

    @Autowired
    private I18NProvider locales;

    @Test
    void setsJvmDefaultLocaleToRoot() {
        assertThat(Locale.getDefault()).isEqualTo(Locale.ROOT);
    }

    /** Vaadin uses the only provided locale for the session and for the {@code lang} attribute of the page. */
    @Test
    void providesOnlyOneLocale() {
        assertThat(locales.getProvidedLocales()).containsExactly(Locale.of("en", "FI"));
    }
}
