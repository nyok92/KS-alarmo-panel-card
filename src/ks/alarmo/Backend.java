// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

/**
 * The integrations this plugin works with. House Modes &amp; Alarm Center is built on Alarmo and speaks the same way under
 * names of its own, so one word tells them apart: the domain of the services, commands, events and REST paths.
 */
enum Backend {
    ALARMO("alarmo", "Alarmo"),
    HOUSE_MODES("house_modes", "House Modes & Alarm Center");

    final String domain;
    final String title;

    Backend(String domain, String title) {
        this.domain = domain;
        this.title = title;
    }

    String command(String name) { return domain + "/" + name; }
    String updates() { return domain + "_updated"; }
    String api(String name) { return "/api/" + domain + "/" + name; }

    /**
     * Whether an error means the integration is not there: Home Assistant does not know its commands, or they fail
     * because it is not set up.
     */
    static boolean missing(String code) { return code.equals("unknown_command") || code.equals("unknown_error"); }
}
