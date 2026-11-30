package net.noumezon.rac;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Comparator;

/** Runs every static no-argument {@code test*} method of the test classes. */
public final class TestRunner {
    private static final String[] TESTS = {
        "net.noumezon.rac.CardTest",
        "net.noumezon.rac.ClassFileRewriterTest",
        "net.noumezon.rac.JnlpTest",
        "net.noumezon.rac.RedactorTest",
        "net.noumezon.rac.DownloadWatcherTest",
        "net.noumezon.rac.RunningViewerTest",
        "net.noumezon.rac.ExceptionTraceTest",
        "net.noumezon.rac.JavaRuntimeTest",
        "net.noumezon.rac.DerTest",
        "net.noumezon.rac.CertificatesTest",
        "net.noumezon.rac.KnownCardsTest",
        "net.noumezon.rac.WebSessionTest",
        "net.noumezon.rac.EndpointTest",
        "net.noumezon.rac.EnrollmentTest",
        "net.noumezon.rac.ViewerTlsTest",
        "net.noumezon.rac.AppearanceTest",
        "net.noumezon.rac.AppIconTest",
        "net.noumezon.rac.ViewerSettingsTest",
        "net.noumezon.rac.CardApiTest",
        "net.noumezon.rac.ProbeTest",
        "net.noumezon.rac.MediaActivityTest",
        "net.noumezon.rac.StartWindowTest",
        "net.noumezon.rac.vm.PortableDriveLibraryTest",
        "net.noumezon.rac.kvm.RemoteLayoutTest",
        "net.noumezon.rac.kvm.KeyTranslatorTest",
        "net.noumezon.rac.kvm.KvmKeyboardTest",
        "net.noumezon.rac.kvm.ScreenTextTest",
        "net.noumezon.rac.VendorVmTest",
        "net.noumezon.rac.kvm.VendorKvmTest",
        "net.noumezon.rac.kvm.FrameSourceTest",
        "net.noumezon.rac.kvm.ScreenMappingTest",
        "net.noumezon.rac.kvm.ConsoleViewTest",
        "net.noumezon.rac.kvm.ConsoleWindowTest",
        "net.noumezon.rac.kvm.ScreenshotSelectionTest",
        "net.noumezon.rac.ModernConsoleTest",
        "net.noumezon.rac.ControlLinkTest",
        "net.noumezon.rac.LauncherControlsTest",
    };

    private TestRunner() {}

    /** Runs every test, or with arguments only the classes they name, such as {@code StartWindowTest}. */
    public static void main(String[] args) throws Exception {
        int passed = 0;
        int failed = 0;
        int skipped = 0;
        for (String name : TESTS) {
            if (args.length > 0 && !Arrays.asList(args).contains(name.substring(name.lastIndexOf('.') + 1))) {
                continue;
            }
            Class<?> test = Class.forName(name);
            Method[] methods = test.getDeclaredMethods();
            Arrays.sort(methods, new Comparator<Method>() {
                @Override
                public int compare(Method a, Method b) {
                    return a.getName().compareTo(b.getName());
                }
            });
            for (Method method : methods) {
                if (!method.getName().startsWith("test") || !Modifier.isStatic(method.getModifiers())
                        || method.getParameterTypes().length != 0) {
                    continue;
                }
                String label = test.getSimpleName() + "." + method.getName();
                method.setAccessible(true);
                try {
                    method.invoke(null);
                    passed++;
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Check.Skipped) {
                        skipped++;
                        System.out.println("SKIP " + label + ": " + cause.getMessage());
                    } else {
                        failed++;
                        System.out.println("FAIL " + label + ": " + cause);
                        cause.printStackTrace(System.out);
                    }
                }
            }
        }
        System.out.println(passed + " passed, " + failed + " failed, " + skipped + " skipped");
        System.exit(failed == 0 ? 0 : 1);
    }
}
