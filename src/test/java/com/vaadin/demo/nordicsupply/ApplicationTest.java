package com.vaadin.demo.nordicsupply;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import com.vaadin.flow.i18n.I18NProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ApplicationTest {

    @Autowired
    private I18NProvider locales;

    @Test
    void setsJvmDefaultLocaleToRoot() {
        assertThat(Locale.getDefault()).isEqualTo(Locale.ROOT);
    }

    @Test
    void providesOnlyOneLocale() {
        assertThat(locales.getProvidedLocales()).containsExactly(Locale.of("en", "FI"));
    }
}
