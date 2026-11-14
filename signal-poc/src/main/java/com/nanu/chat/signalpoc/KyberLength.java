package com.nanu.chat.signalpoc;

import org.signal.libsignal.protocol.kem.KEMKeyPair;
import org.signal.libsignal.protocol.kem.KEMKeyType;
import org.signal.libsignal.protocol.kem.KEMPublicKey;

public class KyberLength {
    public static void main(String[] args) {
        KEMKeyPair pair = KEMKeyPair.generate(KEMKeyType.KYBER_1024);
        KEMPublicKey pub = pair.getPublicKey();
        byte[] ser = pub.serialize();
        System.out.println("Kyber1024 serialized public key length: " + ser.length);
        System.out.println("Server expects: 1568");
        if (ser.length != 1568) {
            System.out.println("MISMATCH");
        } else {
            System.out.println("MATCH");
        }
    }
}