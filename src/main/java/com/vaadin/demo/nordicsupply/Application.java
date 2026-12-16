package com.vaadin.demo.nordicsupply;

import java.util.Locale;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.ColorScheme;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.router.PageTitleGenerator;
import com.vaadin.flow.server.AppShellSettings;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

/**
 * The Spring Boot entry point and the Vaadin app shell of the AI integrations demo. The demo shows Vaadin's AI
 * components in the back office of Nordic Supply, a fictional outdoor-equipment wholesaler. Each business case has
 * its own view. All views share one theme, one dataset and one model configuration.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@StyleSheet("styles.css")
@ColorScheme(ColorScheme.Value.DARK)
@Push
public class Application implements AppShellConfigurator {

    static {
        // The case-insensitive search converts the search term to lower case in the JVM and the columns in H2.
        // Both use the JVM's default locale. Some locales have their own case rules, for example Turkish. The
        // default locale is fixed here so that the search works the same on every machine. The Vaadin session
        // gets its locale from DisplayLocale.
        Locale.setDefault(Locale.ROOT);
    }

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }

    @Override
    public void configurePage(AppShellSettings settings) {
        settings.addFavIcon("icon", "icons/favicon.svg", "any");
    }

    @Bean
    PageTitleGenerator pageTitleGenerator() {
        return context -> context.value() + " | Nordic Supply (Vaadin AI Integrations Demo)";
    }
}
