package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A film gives up sharpness when too few of its pictures arrive, and only then. */
class KeepsUpTest {
    @Test
    void steps() {
        assertEquals(0, Tab.tooSharp(51, 60), "nearly all of them");
        assertEquals(0, Tab.tooSharp(24, 24), "a movie has no more than that");
        assertEquals(0, Tab.tooSharp(55, 120), "nobody needs more than 60");
        assertEquals(0, Tab.tooSharp(1, 0), "it stands still");
        assertEquals(1, Tab.tooSharp(34, 60));
        assertEquals(2, Tab.tooSharp(14, 60));
    }
}
