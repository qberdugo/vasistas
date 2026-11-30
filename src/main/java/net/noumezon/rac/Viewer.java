package net.noumezon.rac;

/** The two HP viewers this client runs. No other JNLP main class is ever started. */
enum Viewer {
    KVM("kvm", "com.avocent.kvm.client.Main", "avctKVM.jar", "Vasistas Console",
            "\"Launch KVM Viewer\""),
    VMEDIA("vmedia", "com.avocent.vm.VirtualMedia", "avctVM.jar", "Vasistas Virtual Media",
            "the virtual media launch button (vKVM & vMedia page, near \"Launch KVM Viewer\")");

    final String command;
    final String mainClass;
    final String jar;
    final String title;
    /** What to click in the card's web page, as it reads after "click". */
    final String launchControl;

    Viewer(String command, String mainClass, String jar, String title, String launchControl) {
        this.command = command;
        this.mainClass = mainClass;
        this.jar = jar;
        this.title = title;
        this.launchControl = launchControl;
    }

    String mainClassEntry() {
        return mainClass.replace('.', '/') + ".class";
    }

    static Viewer forMainClass(String mainClass) {
        for (Viewer v : values()) {
            if (v.mainClass.equals(mainClass)) {
                return v;
            }
        }
        return null;
    }
}
