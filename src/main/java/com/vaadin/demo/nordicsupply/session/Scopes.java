package com.vaadin.demo.nordicsupply.session;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** The fixed list of scopes. The database refers to a scope by its key. User input is never turned into a scope. */
public final class Scopes {

    public static final Scope ALL = Scope.of("all", "Head office", "FI", "EE", "SE", "NO", "DK", "DE");
    public static final Scope FI_EE = Scope.of("fi_ee", "Finland and Estonia", "FI", "EE");
    public static final Scope SE_NO = Scope.of("se_no", "Sweden and Norway", "SE", "NO");
    public static final Scope DK_DE = Scope.of("dk_de", "Denmark and Germany", "DK", "DE");

    public static final Scope FI = Scope.of("fi", "Finland", "FI");
    public static final Scope EE = Scope.of("ee", "Estonia", "EE");
    public static final Scope SE = Scope.of("se", "Sweden", "SE");
    public static final Scope NO = Scope.of("no", "Norway", "NO");
    public static final Scope DK = Scope.of("dk", "Denmark", "DK");
    public static final Scope DE = Scope.of("de", "Germany", "DE");

    private static final List<Scope> ROLE_SCOPES = List.of(ALL, FI_EE, SE_NO, DK_DE);

    private static final List<Scope> COUNTRY_SCOPES = List.of(FI, EE, SE, NO, DK, DE);

    private Scopes() {}

    public static List<Scope> roleScopes() {
        return ROLE_SCOPES;
    }

    public static Optional<Scope> roleScope(String key) {
        return ROLE_SCOPES.stream().filter(scope -> scope.key().equals(key)).findFirst();
    }

    public static List<Scope> all() {
        return Stream.concat(ROLE_SCOPES.stream(), COUNTRY_SCOPES.stream()).toList();
    }

    public static List<Scope> filtersWithin(Scope region) {
        var countries =
                COUNTRY_SCOPES.stream().filter(country -> region.countries().containsAll(country.countries()));
        return Stream.concat(Stream.of(region), countries).toList();
    }
}
