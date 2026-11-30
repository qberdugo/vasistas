package net.noumezon.rac;

import java.util.Arrays;

final class RedactorTest {
    private RedactorTest() {}

    static void testMasksKnownSecrets() {
        Redactor r = new Redactor(Arrays.asList("s3cret!", "ab"));
        Check.equal("login with **** done", r.redact("login with s3cret! done"));
        Check.equal("encoded ****", r.redact("encoded s3cret%21"));
        Check.equal("short ab stays", r.redact("short ab stays"));
    }

    static void testMasksCredentialArguments() {
        Redactor r = new Redactor(Arrays.<String>asList());
        Check.equal("args ip=192.0.2.10 user=**** passwd=****, done",
                r.redact("args ip=192.0.2.10 user=alice passwd=x9, done"));
        Check.equal("Password=****&next=1", r.redact("Password=hunter2&next=1"));
    }
}
