# Security policy

## Reporting a vulnerability

Please report security problems privately, through
[GitHub's private vulnerability reporting](https://github.com/qberdugo/vasistas/security/advisories/new),
not in a public issue. Include what you found, how to reproduce it, and the
versions of Vasistas, your system and the card's firmware.

Fixes go into the next release; older releases aren't updated.

## In scope

Problems in this app, for example:

- the card's password, or a launch file's one-time sign-in, ending up in a
  log, a file, a command line or another process;
- the app accepting a key other than the one saved for the card;
- the app starting anything other than the card's own viewers;
- the old TLS settings that HP's viewers need applying beyond the viewers'
  own process.

## Known limits of the card

The card's firmware has weaknesses that this app can't fix. The README's
[Security section](README.md#security) describes how the app works around
them:

- the card speaks only SSLv3 and TLS 1.0;
- it accepts insecure TLS renegotiation (CVE-2009-3555);
- HP's viewers can only use 3DES, and only with the card's key;
- its web page also answers over plain HTTP, which can't be turned off.

Please report these only if the app makes one of them worse.
