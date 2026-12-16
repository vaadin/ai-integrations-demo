package com.vaadin.demo.nordicsupply.ai.budget;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.UUID;
import java.util.regex.Pattern;

import com.vaadin.flow.server.VaadinRequest;

/**
 * Identifies who sends an AI request: the session id and the client IP address. The logs contain only the session id.
 * The budget counts requests by the IP address, and no log contains it. The demo has no login and anyone can switch the
 * selected demo user, so the demo user does not identify a person.
 * <p>
 * Create a caller on the Vaadin request thread. The AI request itself runs on another thread, where no
 * {@link VaadinRequest} is available.
 *
 * @param visit the random id of the {@code Visit}, which stands for one browser session. It is not the id of the HTTP
 *     session.
 * @param address the client IP address, or {@code null} when there is no current request
 */
public record Caller(UUID visit, String address) {

    /** The key for callers without an IP address. All of them share the same counters. */
    static final String UNKNOWN = "-";

    /**
     * Matches a string that has only the characters of an IP address literal. {@link InetAddress#getByName} can start a
     * DNS lookup for other strings, so {@link #addressKey} does not pass them to it.
     */
    private static final Pattern IP_LITERAL = Pattern.compile("[0-9A-Fa-f:.]+");

    private static final int IPV6_BYTES = 16;

    /**
     * The length of an IPv6 /64 prefix in bytes. A household or a server usually gets a whole /64 network, so all
     * addresses in it count as one.
     */
    private static final int PREFIX_BYTES = 8;

    /**
     * Creates the caller for the current Vaadin request. Behind a reverse proxy the address is the client address from
     * {@code X-Forwarded-For}, because {@code application.properties} sets
     * {@code server.forward-headers-strategy=native}.
     *
     * @param visit the session id, from {@code Visit}
     */
    public static Caller current(UUID visit) {
        var request = VaadinRequest.getCurrent();
        return new Caller(visit, request == null ? null : request.getRemoteAddr());
    }

    /**
     * Returns the key under which the budget counts this caller. An IPv4 address is its own key. An IPv6 address is
     * reduced to its /64 prefix, for example {@code 2001:db8:1:2::/64}. An IPv4-mapped IPv6 address and a value that is
     * not a valid IP address are returned unchanged.
     *
     * @return the key, or {@link #UNKNOWN} when the address is {@code null}
     */
    public String addressKey() {
        if (address == null) {
            return UNKNOWN;
        }
        if (address.indexOf(':') < 0) {
            return address;
        }
        // Remove the zone id of a link-local address, as in fe80::1%eth0. It is not part of the address.
        var zoneless = address.substring(0, address.indexOf('%') < 0 ? address.length() : address.indexOf('%'));
        if (!IP_LITERAL.matcher(zoneless).matches()) {
            return address;
        }
        try {
            // The pattern check above makes sure that getByName only parses the literal and does no DNS lookup.
            var bytes = InetAddress.getByName(zoneless).getAddress();
            if (bytes.length == IPV6_BYTES) {
                return prefix(bytes);
            }
        } catch (UnknownHostException e) {
            // Not a valid IP address. Use the value unchanged.
        }
        return address;
    }

    private static String prefix(byte[] bytes) {
        var groups = new StringBuilder();
        for (int i = 0; i < PREFIX_BYTES; i += 2) {
            if (!groups.isEmpty()) {
                groups.append(':');
            }
            groups.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff)));
        }
        return groups + "::/64";
    }
}
