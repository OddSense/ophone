package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AddressTest {
    @Test
    void addressOrQuestion() {
        String[][] all = {
            {"minecraft.wiki", "https://minecraft.wiki"}, {" youtube.com/watch?v=1 ", "https://youtube.com/watch?v=1"}, {"http://example.com/a b", "https://www.google.com/search?q=http%3A%2F%2Fexample.com%2Fa+b"},
            {"HTTPS://Example.com", "HTTPS://Example.com"}, {"how to find diamonds", "https://www.google.com/search?q=how+to+find+diamonds"}, {"3.5 hours", "https://www.google.com/search?q=3.5+hours"},
            {"what is 1.21.11", "https://www.google.com/search?q=what+is+1.21.11"}, {"1.21.11", "https://www.google.com/search?q=1.21.11"}, {"file:///etc/passwd", "https://www.google.com/search?q=file%3A%2F%2F%2Fetc%2Fpasswd"},
            {"javascript:alert(1)", "https://www.google.com/search?q=javascript%3Aalert%281%29"}, {"chrome://settings", "https://www.google.com/search?q=chrome%3A%2F%2Fsettings"}, {"", ""}, {"localhost:80", "https://www.google.com/search?q=localhost%3A80"},
        };
        for (String[] one : all) assertEquals(one[1], Web.address(one[0]), one[0]);
    }
}
