package com.avocent.kvm.c;

/** Compile-time declaration of the connection's keyboard in HP's avctKVM.jar. Never packaged. */
public interface kb {
    void a(int usage) throws java.io.IOException;

    void b(int usage) throws java.io.IOException;
}
