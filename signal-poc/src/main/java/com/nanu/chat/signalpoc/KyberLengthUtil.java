package com.nanu.chat.signalpoc;

import org.signal.libsignal.protocol.kem.KEMKeyPair;
import org.signal.libsignal.protocol.kem.KEMKeyType;
import org.signal.libsignal.protocol.kem.KEMPublicKey;

public class KyberLengthUtil {
    public static int measureKyberPublicKeyLength() {
        KEMKeyPair pair = KEMKeyPair.generate(KEMKeyType.KYBER_1024);
        KEMPublicKey pub = pair.getPublicKey();
        byte[] ser = pub.serialize();
        android.util.Log.d("KyberLengthUtil", "Kyber1024 serialized public key length: " + ser.length);
        return ser.length;
    }
}