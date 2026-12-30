package com.studiobing.ophone.far;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static com.studiobing.ophone.far.Side.until;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phones that aren't on the same server, with made-up relays on this computer. */
class FarTest {
    private static byte[] hex(String text) {
        return HexFormat.of().parseHex(text.replaceAll("\\s", "").toLowerCase());
    }

    // ---------------------------------------------------------------- the official numbers

    /** Everything from BIP 340's own file. */
    @Test
    void schnorr() throws Exception {
        int signed = 0, checked = 0;
        for (String line : new String(getClass().getResourceAsStream("/bip340.csv").readAllBytes(), StandardCharsets.UTF_8).lines().skip(1).toList()) {
            String[] part = line.split(",", -1);
            if (!part[1].isEmpty()) {
                assertArrayEquals(hex(part[2]), Curve.open(hex(part[1])), "key " + part[0]);
                assertArrayEquals(hex(part[5]), Curve.sign(hex(part[1]), hex(part[4]), hex(part[3])), "signature " + part[0]);
                signed++;
            }
            assertEquals(part[6].equals("TRUE"), Curve.verify(hex(part[2]), hex(part[4]), hex(part[5])), part[7]);
            checked++;
        }
        assertEquals(19, checked);
        assertEquals(8, signed);
    }

    /** RFC 9180, A.2.1. */
    @Test
    void hpke() throws Exception {
        byte[] info = hex("4f6465206f6e2061204772656369616e2055726e"), plain = hex("4265617574792069732074727574682c20747275746820626561757479"), with = hex("436f756e742d30");
        Seal.Pair once = new Seal.Pair(hex("f4ec9b33b792c372c1d2c2063507b684ef925b8c75a42dbcbf57d63ccd381600"), hex("1afa08d3dec047a643885163f1180476fa7ddb54c6a8029ea33f95796bf2ac4a"));
        Seal.Pair to = new Seal.Pair(hex("8057991eef8f1f1af18f4a9491d16a1ce333f695d4db8e38da75975c4478e0fb"), hex("4310ee97d88cc1f088a5576c77ab0cf5c3ac797f3d95139c6c84b5429c59662a"));
        byte[] closed = Seal.close(once, to.open(), info, with, plain);
        assertArrayEquals(Seal.join(once.open(), hex("1c5250d8034ec2b784ba2cfd69dbdb8af406cfe3ff938e131f0def8c8b60b4db21993c62ce81883d2dd1b51a28")), closed);
        assertArrayEquals(plain, Seal.open(to, info, with, closed));
        for (int i = 0; i < closed.length; i += 7) {
            byte[] changed = closed.clone();
            changed[i] ^= 1;
            assertThrows(GeneralSecurityException.class, () -> Seal.open(to, info, with, changed));
        }
        assertThrows(GeneralSecurityException.class, () -> Seal.open(to, with, with, closed));
        assertThrows(GeneralSecurityException.class, () -> Seal.open(Seal.pair(), info, with, closed));
        assertThrows(GeneralSecurityException.class, () -> Seal.close(new byte[32], info, with, plain), "a key that isn't one");
    }

    // ---------------------------------------------------------------- who somebody is

    @Test
    void claims() throws Exception {
        TestAccount kai = new TestAccount("Kai"), noor = new TestAccount("Noor");
        Ring ring = Ring.make(), other = Ring.make();
        long now = System.currentTimeMillis();
        Claim claim = Claim.make(ring, kai.id(), "Kai", now, kai.proof());
        assertTrue(claim.real(noor, now));
        Event event = claim.event(ring, now, 1000, false);
        assertTrue(event.real());
        assertNotNull(Claim.open(event, kai.id(), noor, now));
        assertNull(Claim.open(event, noor.id(), noor, now), "somebody else's");
        assertNull(Claim.listed(event), "nobody can come across it");
        Event listed = claim.event(ring, now, 1000, true);
        assertEquals(kai.id(), Claim.listed(listed));
        assertNotNull(Claim.open(listed, kai.id(), noor, now));
        // A few hundred times: what's encrypted is random letters, and three of them can say "Kai" by chance, but never each time.
        int named = 0;
        for (int i = 0; i < 300; i++) {
            String all = claim.event(ring, now, 1000, false).json().toString();
            assertFalse(all.contains(kai.id().toString()));
            if (all.contains("Kai")) named++;
        }
        System.out.println("LIVE \"Kai\" by chance: " + named + " of 300, letters in one: " + event.json().toString().length());
        assertTrue(named < 30, "The name can be read");

        // Another phone copies what Kai has said, and only changes where letters go.
        Claim mine = new Claim(kai.id(), "Kai", now, Curve.open(other.box()), claim.seal(), claim.hand(), claim.until(), claim.open(), claim.proof(), claim.signature());
        assertFalse(mine.real(noor, now));
        assertNull(Claim.open(mine.event(other, now, 1000, false), kai.id(), noor, now));
        assertNull(Claim.open(Event.of(other.box(), now / 1000, Claim.KIND, event.tags(), event.content()), kai.id(), noor, now), "all of it, from another key");
        // Noor's own account can't speak for Kai.
        assertFalse(Claim.make(other, kai.id(), "Kai", now, noor.proof()).real(noor, now));
        // A key that nobody has signed.
        Account.Proof proof = kai.proof();
        assertFalse(Claim.make(other, kai.id(), "Kai", now, new Account.Proof(proof.until(), proof.open(), new byte[256], proof.secret())).real(noor, now));
        assertFalse(Claim.make(other, kai.id(), "Kai", now, new Account.Proof(proof.until() + 1, proof.open(), proof.signature(), proof.secret())).real(noor, now));
        assertFalse(Claim.make(ring, kai.id(), "Kai", now - 40L * 24 * 3600 * 1000, proof).real(noor, now), "from before that key was there");
        assertFalse(Claim.make(ring, kai.id(), "Kai", now + 3L * 24 * 3600 * 1000, proof).real(noor, now), "from the future");
        assertFalse(Claim.make(ring, kai.id(), "K a i", now, proof).real(noor, now));
        assertNull(Claim.read(new JsonObject()));
    }

    @Test
    void letters() throws Exception {
        TestAccount kai = new TestAccount("Kai"), noor = new TestAccount("Noor"), zuri = new TestAccount("Zuri");
        Ring k = Ring.make(), n = Ring.make(), z = Ring.make();
        long now = System.currentTimeMillis();
        Claim ofKai = Claim.make(k, kai.id(), "Kai", now, kai.proof()), ofNoor = Claim.make(n, noor.id(), "Noor", now, noor.proof()), ofZuri = Claim.make(z, zuri.id(), "Zuri", now, zuri.proof());
        Letter letter = new Letter(Letter.newId(), now, kai.id(), noor.id(), Letter.Kind.TEXT, "hello", null, null, List.of());
        String closed = letter.close(k, ofNoor);
        Letter.Opened opened = Letter.open(closed, n, noor.id());
        assertEquals(letter, opened.letter());
        assertTrue(opened.by(ofKai, n));
        assertFalse(opened.by(ofZuri, n), "from somebody else");
        assertNull(Letter.open(closed, z, zuri.id()), "for somebody else");
        for (int i = 0; i < 40; i++) {
            byte[] all = Base64.getDecoder().decode(closed);
            all[new Random(i).nextInt(all.length)] ^= 4;
            assertNull(Letter.open(Base64.getEncoder().encodeToString(all), n, noor.id()));
        }
        // Zuri writes as if it was Kai.
        assertFalse(Letter.open(letter.close(z, ofNoor), n, noor.id()).by(ofKai, n));
        // Noor passes on what Kai wrote to her, as if it was for Zuri.
        Letter.Opened mine = Letter.open(closed, n, noor.id());
        byte[] on = Seal.join(mine.signature(), java.nio.ByteBuffer.allocate(4).putInt(mine.what().length).array(), mine.what());
        assertNull(Letter.open(Base64.getEncoder().encodeToString(Seal.close(ofZuri.seal(), "oPhone letter 1".getBytes(), ofZuri.box(), Arrays.copyOf(on, 512))), z, zuri.id()));

        // Short and long ones can't be told apart by much.
        Set<Integer> sizes = new HashSet<>();
        for (int i = 1; i < 60; i += 7) sizes.add(new Letter(Letter.newId(), now, kai.id(), noor.id(), Letter.Kind.TEXT, "x".repeat(i), null, null, List.of()).close(k, ofNoor).length());
        assertEquals(1, sizes.size());
        Letter most = new Letter(Letter.newId(), now, kai.id(), noor.id(), Letter.Kind.TEXT, "\u4f60".repeat(Letter.LONGEST), null, null, List.of());
        assertEquals(most, Letter.open(most.close(k, ofNoor), n, noor.id()).letter());

        assertEquals("red and more", Letter.clean(" §cred\nand \u202emore\u0007 ").replaceAll(" +", " "));
        assertEquals(Letter.LONGEST, Letter.clean("x".repeat(9000)).length());
    }

    /** Whatever somebody could put into a letter that's signed well. */
    @Test
    void nonsense() {
        String good = "{\"id\":\"" + "a".repeat(32) + "\",\"time\":5,\"from\":\"" + new UUID(1, 2) + "\",\"to\":\"" + new UUID(3, 4) + "\",\"kind\":\"parcel\",\"parcel\":{\"sort\":\"photo\",\"places\":[\"https://a\"],\"key\":\""
            + Base64.getEncoder().encodeToString(new byte[32]) + "\",\"nonce\":\"" + Base64.getEncoder().encodeToString(new byte[12]) + "\",\"hash\":\"" + "b".repeat(64) + "\",\"size\":100,\"wide\":3,\"high\":4,\"seconds\":0,\"look\":\"\"}}";
        assertNotNull(read(good));
        String[][] changes = {{"\"size\":100", "\"size\":99999999999"}, {"\"size\":100", "\"size\":500000000"}, {"\"size\":100", "\"size\":-1"}, {"\"wide\":3", "\"wide\":100000"}, {"\"wide\":3", "\"wide\":{}"},
            {"\"high\":4", "\"high\":0"}, {"b".repeat(64), "../../etc"}, {"a".repeat(32), "../x"}, {"\"photo\"", "\"program\""}, {"\"parcel\",", "\"text\","}, {"\"parcel\",", "\"other\","}, {"\"time\":5", "\"time\":[]"},
            {"\"look\":\"\"", "\"look\":\"" + "A".repeat(20_000) + "\""}, {"\"look\":\"\"", "\"look\":\"!\""}, {"[\"https://a\"]", "\"x\""}, {new UUID(1, 2).toString(), "Kai"}};
        for (String[] change : changes) {
            Letter letter = read(good.replace(change[0], change[1]));
            if (letter != null) assertTrue(letter.parcel().places().isEmpty(), change[1]);
        }
    }

    private static Letter read(String json) {
        return Letter.read(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
    }

    // ---------------------------------------------------------------- two phones

    @Test
    void talk() throws Exception {
        try (TestRelay one = new TestRelay(); TestRelay two = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), one, two); Side noor = new Side(new TestAccount("Noor"), one, two)) {
            kai.knows(noor);
            noor.knows(kai);
            until("both are known", () -> one.events.size() == 2 && two.events.size() == 2);
            Letter hello = kai.far.text(noor.id(), "hello", null);
            until("it's there", () -> kai.states.get(hello.id()) == Far.State.ARRIVED);
            assertEquals(List.of("hello"), noor.texts());
            assertTrue(kai.path.indexOf("SENT") < kai.path.indexOf("ARRIVED") && kai.path.contains("SENT"), kai.path.toString());
            assertTrue(kai.far.reaches(noor.id()) && kai.far.mutual(noor.id()) && kai.far.connected());
            noor.far.read(kai.id(), List.of(hello.id()));
            until("it was read", () -> kai.states.get(hello.id()) == Far.State.READ);
            Letter answer = noor.far.text(kai.id(), "hi Kai", hello.id());
            kai.far.react(noor.id(), hello.id(), "heart");
            until("the answer is there", () -> !kai.letters.isEmpty() && noor.letters.size() == 2);
            assertEquals(hello.id(), kai.letters.getFirst().about());
            assertEquals(answer.id(), kai.letters.getFirst().id());
            assertEquals(Letter.Kind.REACTION, noor.letters.get(1).kind());
            Thread.sleep(500);
            assertEquals(2, noor.letters.size(), "each one once, although there are two relays");

            // What the relays know.
            Set<String> from = new HashSet<>();
            int letters = 0;
            for (JsonObject event : one.events) {
                String all = event.toString();
                for (String secret : new String[]{"hello", "Kai", "Noor", kai.id().toString(), noor.id().toString(), kai.id().toString().replace("-", "")}) assertFalse(all.contains(secret), secret);
                if (event.get("kind").getAsInt() == Far.LETTERS) {
                    letters++;
                    from.add(event.get("pubkey").getAsString());
                    assertTrue(all.contains("expiration"));
                }
            }
            assertEquals(letters, from.size(), "never from the same key twice");

            // Somebody has kept a letter and sends it again, as it was and in another envelope.
            JsonObject old = one.events.stream().filter(event -> event.get("kind").getAsInt() == Far.LETTERS).findFirst().orElseThrow();
            Event kept = Event.read(old);
            two.bring(Event.of(Curve.secret(), System.currentTimeMillis() / 1000, Far.LETTERS, kept.tags(), kept.content()).json());
            Thread.sleep(600);
            assertEquals(2, noor.letters.size());
            // Also after the game was closed.
            noor.close();
            noor.open();
            until("it's connected again", noor.far::connected);
            Thread.sleep(600);
            assertEquals(2, noor.letters.size());
        }
    }

    @Test
    void waits() throws Exception {
        try (TestRelay relay = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), relay)) {
            until("it's connected", kai.far::connected);
            TestAccount zuri = new TestAccount("Zuri");
            Letter first = kai.far.text(zuri.id(), "one", null);
            until("nobody's there", () -> kai.states.get(first.id()) == Far.State.WAITING);
            assertFalse(kai.far.reaches(zuri.id()));
            // Kai closes the game, and opens it again later.
            kai.close();
            kai.open();
            until("it's connected", kai.far::connected);
            try (Side other = new Side(zuri, relay)) {
                other.knows(kai);
                until("it has got a phone now", () -> kai.states.get(first.id()) == Far.State.ARRIVED);
                assertEquals(List.of("one"), other.texts());
                // Zuri is away now, and gets the rest later.
                other.close();
                Letter second = kai.far.text(zuri.id(), "two", null), third = kai.far.text(zuri.id(), "three", null);
                until("they're with the relay", () -> kai.states.get(third.id()) == Far.State.SENT && kai.states.get(second.id()) == Far.State.SENT);
                // And so is Kai's connection.
                kai.far.on(false);
                Letter fourth = kai.far.text(zuri.id(), "four", null);
                until("it's waiting", () -> kai.states.get(fourth.id()) == Far.State.WAITING);
                other.open();
                until("it has the ones from before", () -> other.letters.size() == 3);
                kai.far.on(true);
                until("everything's there", () -> kai.states.get(fourth.id()) == Far.State.ARRIVED && kai.states.get(second.id()) == Far.State.ARRIVED);
                assertEquals(List.of("one", "two", "three", "four"), other.letters.stream().sorted(java.util.Comparator.comparing(Letter::time)).map(Letter::text).toList());
            }
        }
    }

    @Test
    void trouble() throws Exception {
        try (TestRelay one = new TestRelay(); TestRelay two = new TestRelay()) {
            one.shut = true;
            two.strict = true;
            try (Side kai = new Side(new TestAccount("Kai"), one, two); Side noor = new Side(new TestAccount("Noor"), one, two)) {
                kai.knows(noor);
                noor.knows(kai);
                until("one of them is enough", () -> two.events.size() == 2 && two.proofs == 2);
                Letter first = kai.far.text(noor.id(), "one", null);
                until("it's there", () -> kai.states.get(first.id()) == Far.State.ARRIVED);
                // The connection's gone in the middle of it, and comes back by itself.
                two.throwOut();
                Letter second = kai.far.text(noor.id(), "two", null);
                until("it's there", () -> kai.states.get(second.id()) == Far.State.ARRIVED);
                assertEquals(List.of("one", "two"), noor.texts());
                two.refuses = true;
                Letter third = kai.far.text(noor.id(), "three", null);
                long since = System.nanoTime();
                while (kai.states.get(third.id()) != Far.State.LOST && System.nanoTime() - since < 70e9) Thread.sleep(20);
                assertEquals(Far.State.LOST, kai.states.get(third.id()));
            }
        }
    }

    /** A letter was already on its way when the connection broke, so nobody ever says anything about it. */
    @Test
    void drops() throws Exception {
        try (TestRelay relay = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), relay); Side noor = new Side(new TestAccount("Noor"), relay)) {
            kai.knows(noor);
            noor.knows(kai);
            until("both are known", () -> relay.events.size() == 2);
            Letter first = kai.far.text(noor.id(), "one", null);
            until("it's there", () -> kai.states.get(first.id()) == Far.State.ARRIVED);
            relay.drops = true;
            long since = System.nanoTime();
            Letter second = kai.far.text(noor.id(), "two", null);
            until("it's there", () -> kai.states.get(second.id()) == Far.State.ARRIVED);
            assertFalse(relay.drops);
            assertEquals(List.of("one", "two"), noor.texts());
            long took = (System.nanoTime() - since) / 1_000_000;
            System.out.println("LIVE a letter that got lost with its connection took " + took + " ms");
            assertTrue(took < 12_000, "right after it's connected again, not after " + took + " ms");
        }
    }

    @Test
    void pretenders() throws Exception {
        try (TestRelay relay = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), relay); Side noor = new Side(new TestAccount("Noor"), relay);
             Side mallory = new Side(new TestAccount("Mallory"), relay)) {
            noor.knows(kai);
            kai.knows(noor);
            until("all are known", () -> relay.events.size() == 3);
            // Mallory isn't one of Noor's contacts.
            Letter letter = mallory.far.text(noor.id(), "buy now", null);
            until("it's with the strangers", () -> noor.strangers.contains("Mallory"));
            Thread.sleep(2600);
            assertEquals(Far.State.SENT, mallory.states.get(letter.id()), "and never hears that it has arrived");
            for (int i = 0; i < 40; i++) mallory.far.text(noor.id(), "again " + i, null);
            Thread.sleep(3500);
            assertTrue(noor.letters.size() <= 20, "only so many of them, not " + noor.letters.size());
            noor.blocks(mallory);
            int before = noor.letters.size();
            mallory.far.text(noor.id(), "blocked", null);
            Thread.sleep(700);
            assertEquals(before, noor.letters.size());

            // Mallory's phone says that it's Kai's.
            TestAccount fake = new TestAccount(kai.id(), "Kai");
            fake.real = false;
            Ring ring = Ring.make();
            long now = System.currentTimeMillis();
            Account.Proof stolen = new Account.Proof(now + 1000, fake.keys.getPublic().getEncoded(), new byte[256], fake.keys.getPrivate());
            Claim lie = Claim.make(ring, kai.id(), "Kai", now + 5000, stolen);
            relay.bring(lie.event(ring, now + 5000, 100_000_000, false).json());
            Claim ofNoor = relay.events.stream().map(Event::read).map(event -> Claim.open(event, noor.id(), fake, now)).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
            Letter forged = new Letter(Letter.newId(), now, kai.id(), noor.id(), Letter.Kind.TEXT, "it's me, Kai", null, null, List.of());
            relay.bring(Event.of(Curve.secret(), now / 1000, Far.LETTERS, List.of(List.of("p", ofNoor.inbox())), forged.close(ring, ofNoor)).json());
            Thread.sleep(1500);
            assertFalse(noor.texts().contains("it's me, Kai"));
            Letter real = kai.far.text(noor.id(), "it really is", null);
            until("the real one gets through", () -> kai.states.get(real.id()) == Far.State.ARRIVED);
            assertTrue(noor.moved.isEmpty() && noor.texts().contains("it really is"));

            // Kai has a new computer, with the same account.
            Side again = new Side(kai.account, relay);
            again.knows(noor);
            until("it's known", () -> relay.events.stream().filter(event -> event.get("kind").getAsInt() == Claim.KIND).count() == 5);
            Letter other = again.far.text(noor.id(), "new phone", null);
            until("it gets through", () -> again.states.get(other.id()) == Far.State.ARRIVED);
            assertEquals(List.of(kai.id()), noor.moved);
            again.close();
        }
    }

    /** Everybody who wants to be found, and nobody else. */
    @Test
    void list() throws Exception {
        try (TestRelay relay = new TestRelay(); TestRelay second = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), relay, second); Side noor = new Side(new TestAccount("Noor"), relay, second);
             Side zuri = new Side(new TestAccount("Zuri"), relay, second)) {
            kai.far.listed(true);
            noor.far.listed(true);
            until("all are there", () -> second.events.stream().filter(one -> one.get("kind").getAsInt() == Claim.KIND).count() == 3 && second.events.toString().contains(noor.id().toString()) && second.events.toString().contains(kai.id().toString()));
            assertFalse(relay.events.toString().contains(zuri.id().toString()), "Zuri never said yes to that");
            assertTrue(kai.far.everybody().isEmpty(), "nobody has looked");
            zuri.far.browse();
            until("she sees both", () -> zuri.names().equals(Set.of("Kai", "Noor")));
            until("that was all", () -> !zuri.far.reads());
            kai.far.browse();
            until("he sees Noor, and not himself", () -> kai.names().equals(Set.of("Noor")));

            // Somebody new while others are looking.
            zuri.far.listed(true);
            until("she comes in by herself", () -> kai.names().equals(Set.of("Noor", "Zuri")));
            // And right away again, in the same second.
            zuri.far.listed(false);
            until("both have heard that", () -> List.of(relay, second).stream().noneMatch(one -> one.events.toString().contains(zuri.id().toString())));
            zuri.far.listed(true);
            until("she's back", () -> List.of(relay, second).stream().allMatch(one -> one.events.toString().contains(zuri.id().toString())));

            // Without messages from anywhere nobody could reach her, so she isn't in there either.
            zuri.far.listed(false);
            zuri.far.on(false);
            until("she's out of it", () -> List.of(relay, second).stream().noneMatch(one -> one.events.toString().contains(zuri.id().toString())));
            until("and gone", () -> relay.guests.size() == 2);

            // Somebody who says they're Kai, and somebody whose account is real but not their name.
            Ring ring = Ring.make();
            long now = System.currentTimeMillis();
            TestAccount fake = new TestAccount("Fake"), milo = new TestAccount("Milo");
            Account.Proof nobody = new Account.Proof(now + 1000, fake.keys.getPublic().getEncoded(), new byte[256], fake.keys.getPrivate());
            relay.bring(Claim.make(ring, fake.id(), "Fake", now, nobody).event(ring, now, 100_000_000, true).json());
            relay.bring(Claim.make(ring, milo.id(), "Kai", now, milo.proof()).event(ring, now, 100_000_000, true).json());
            Side efe = new Side(new TestAccount("Efe"), relay, second);
            until("it's connected", () -> efe.far.connected());
            efe.far.browse();
            until("they're there", () -> efe.far.everybody().size() == 3);
            until("that was all", () -> !efe.far.reads());
            assertEquals(3, efe.far.everybody().size(), "nobody without a real account");
            assertEquals(2, efe.far.everybody().stream().filter(one -> one.name().equals("Kai")).count(), "as nobody has asked Mojang yet");
            assertTrue(efe.far.everybody().stream().noneMatch(Far.Listed::sure));
            for (Far.Listed one : efe.far.everybody()) efe.far.check(one.player());
            until("the right name", () -> efe.names().equals(Set.of("Kai", "Noor", "Milo")) && efe.far.everybody().stream().allMatch(Far.Listed::sure));

            // They're remembered, and still right after the game was started again.
            efe.close();
            relay.shut = second.shut = true;
            efe.open();
            until("from last time", () -> efe.names().equals(Set.of("Kai", "Noor", "Milo")));
            efe.close();

            // Writing to somebody in the list, who has never heard of him.
            Letter letter = kai.far.text(noor.id(), "hi, I found you in the list", null);
            until("it's there", () -> noor.texts().contains("hi, I found you in the list"));
            assertEquals(List.of("Kai"), noor.strangers);
            kai.far.call(noor.id(), new byte[]{1, 2, 3, 4, 5}, true, () -> {
            });
            until("a call too, and who that is", () -> noor.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.CALL));
            assertEquals(List.of("Kai", "Kai"), noor.strangers);
            assertNotNull(letter);
        }
    }

    /** More of them than a relay hands over at once. */
    @Test
    void crowd() throws Exception {
        try (TestRelay relay = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), relay)) {
            until("he's connected", () -> kai.far.connected());
            Ring ring = Ring.make();
            TestAccount one = new TestAccount("Player0");
            long now = System.currentTimeMillis();
            byte[] open = one.keys.getPublic().getEncoded();
            for (int i = 0; i < 330; i++) {
                UUID id = TestAccount.number("Player" + i);
                long until = now + 100_000_000;
                Claim claim = Claim.make(ring, id, "Player" + i, now - i * 1000L, new Account.Proof(until, open, TestAccount.mojang(id, until, open), one.keys.getPrivate()));
                relay.events.add(claim.event(ring, claim.time(), 100_000_000, true).json());
            }
            relay.most = 100;
            long start = System.nanoTime();
            kai.far.browse();
            until("all of them are there", () -> kai.far.everybody().size() == 330);
            System.out.println("LIVE 330 players after " + (System.nanoTime() - start) / 1_000_000 + " ms, " + relay.events.getFirst().toString().length() + " letters each");
        }
    }

    @Test
    void offline() throws Exception {
        TestAccount nobody = new TestAccount("Player123");
        nobody.real = false;
        try (TestRelay relay = new TestRelay(); Side side = new Side(nobody, relay)) {
            until("it knows", () -> !side.far.able());
            assertFalse(side.far.connected());
            assertTrue(relay.guests.isEmpty() && relay.events.isEmpty());
        }
    }

    @Test
    void many() throws Exception {
        try (TestRelay relay = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), relay)) {
            Side noor = new Side(new TestAccount("Noor"), relay).knows(kai);
            kai.knows(noor);
            until("both are known", () -> relay.events.size() == 2);
            noor.close();
            // A long time of writing, all at once here.
            Claim ofNoor = relay.events.stream().map(Event::read).map(event -> Claim.open(event, noor.id(), kai.account, System.currentTimeMillis())).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
            Ring ring = Ring.read(kai.read("keys", Ring.Saved.class));
            long now = System.currentTimeMillis();
            for (int i = 0; i < 260; i++) {
                Letter letter = new Letter(Letter.newId(), now - i * 1000L, kai.id(), noor.id(), Letter.Kind.TEXT, "number " + i, null, null, List.of());
                relay.events.add(Event.of(ring.box(), (now - i * 1000L) / 1000, Far.LETTERS, List.of(List.of("p", ofNoor.inbox())), letter.close(ring, ofNoor)).json());
            }
            relay.most = 100;
            noor.open();
            until("all of them are there", () -> noor.letters.size() >= 260);
            assertEquals(260, new HashSet<>(noor.texts()).size());
            noor.close();
        }
    }

    // ---------------------------------------------------------------- photos

    @Test
    void parcels() throws Exception {
        Path folder = Files.createTempDirectory("ophone-far");
        byte[] photo = new byte[230_000];
        new Random(4).nextBytes(photo);
        Path file = Files.write(folder.resolve("photo.jpg"), photo);
        try (TestRelay one = new TestRelay(); TestRelay two = new TestRelay(); Side kai = new Side(new TestAccount("Kai"), one, two); Side noor = new Side(new TestAccount("Noor"), one, two)) {
            kai.knows(noor);
            noor.knows(kai);
            Letter sent = kai.far.parcel(noor.id(), file, Letter.Parcel.Sort.PHOTO, 960, 1280, 0, new byte[]{1, 2, 3});
            until("the letter is there", () -> !noor.letters.isEmpty());
            Letter got = noor.letters.getFirst();
            assertEquals(2, got.parcel().places().size(), "a small one is in two places");
            assertArrayEquals(new byte[]{1, 2, 3}, got.parcel().look());
            assertEquals(960, got.parcel().wide());
            assertFalse(new String(one.blobs.values().iterator().next(), StandardCharsets.ISO_8859_1).contains(new String(Arrays.copyOf(photo, 20), StandardCharsets.ISO_8859_1)), "closed");
            // One of the places has lost it, and the other one is enough.
            one.blobs.clear();
            Path to = folder.resolve("got").resolve("a.jpg");
            Boolean[] done = {null};
            noor.far.fetch(got, to, fine -> done[0] = fine);
            until("the photo is there", () -> done[0] != null);
            assertTrue(done[0]);
            assertArrayEquals(photo, Files.readAllBytes(to));
            until("nobody has to keep it anymore", () -> two.blobs.isEmpty());
            assertEquals(Far.State.ARRIVED, kai.states.get(sent.id()));
            assertEquals(-1, kai.far.part(sent.id()));

            // Something else is there than what was sent.
            noor.letters.clear();
            kai.far.parcel(noor.id(), file, Letter.Parcel.Sort.PHOTO, 960, 1280, 0, new byte[0]);
            until("the letter is there", () -> !noor.letters.isEmpty());
            for (TestRelay relay : List.of(one, two)) relay.blobs.replaceAll((hash, what) -> new byte[what.length]);
            done[0] = null;
            noor.far.fetch(noor.letters.getFirst(), folder.resolve("got").resolve("b.jpg"), fine -> done[0] = fine);
            until("it's over", () -> done[0] != null);
            assertFalse(done[0]);
            assertFalse(Files.exists(folder.resolve("got").resolve("b.jpg")));
            // An address that isn't one of the places is never opened.
            Letter.Parcel plan = noor.letters.getFirst().parcel();
            Letter elsewhere = new Letter(Letter.newId(), 5, kai.id(), noor.id(), Letter.Kind.PARCEL, "", new Letter.Parcel(plan.sort(), List.of("http://127.0.0.1:1/" + plan.hash(), one.place() + "/../" + plan.hash()), plan.key(), plan.nonce(),
                plan.hash(), plan.size(), 1, 1, 0, new byte[0]), null, List.of());
            done[0] = null;
            noor.far.fetch(elsewhere, folder.resolve("c.jpg"), fine -> done[0] = fine);
            until("it's over", () -> done[0] != null);
            assertFalse(done[0]);

            one.full = two.full = true;
            Letter never = kai.far.parcel(noor.id(), folder.resolve("nothing.jpg"), Letter.Parcel.Sort.PHOTO, 960, 1280, 0, new byte[0]);
            until("there's no such file", () -> kai.states.get(never.id()) == Far.State.LOST);
        }
    }
}
