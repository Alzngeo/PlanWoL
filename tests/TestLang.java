package com.planwol.app;

import java.util.Map;

/** JVM checks for the .lang text parser. */
public final class TestLang {
    public static void main(String[] args) {
        Map<String, String> parsed = LangText.parse(
                "# comment\r\n"
                        + "app_name=My WOL\r\n"
                        + "tab_devices=Devices\n"
                        + "  spaced = value with spaces  \n"
                        + "invalid line without equals\n"
                        + "bad key!=x\n"
                        + "empty=\n"
                        + "app_name=Overridden\n"
                        + "// slash comment\n");
        check(parsed.size() == 3, "three usable entries, got " + parsed);
        check("Overridden".equals(parsed.get("app_name")), "last duplicate wins");
        check("Devices".equals(parsed.get("tab_devices")), "simple entry");
        check("value with spaces".equals(parsed.get("spaced")), "trimmed value");

        check(LangText.parse(null).isEmpty(), "null is empty");
        check(LangText.parse("").isEmpty(), "empty is empty");
        check(LangText.parse("#only comments\n\n").isEmpty(), "comments only");

        System.out.println("lang checks passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
