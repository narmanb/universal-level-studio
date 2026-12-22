package studio;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RuntimeTest {
    @Test public void launch() { org.junit.Assert.assertEquals(35,android.os.Build.VERSION.SDK_INT); }
}
