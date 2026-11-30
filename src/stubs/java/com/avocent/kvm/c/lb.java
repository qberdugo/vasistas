package com.avocent.kvm.c;

/** Compile-time declaration of the connection's mouse in HP's avctKVM.jar. Never packaged. */
public interface lb {
    void a(int x, int y) throws java.io.IOException;

    void c(int x, int y) throws java.io.IOException;

    void d(int x, int y) throws java.io.IOException;

    void a(int x, int y, int wheel, boolean left, boolean middle, boolean right, int clicks)
            throws java.io.IOException;

    void b(int x, int y, int wheel, boolean left, boolean middle, boolean right, int clicks)
            throws java.io.IOException;
}
