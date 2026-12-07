package app.mpass;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Dimension;
import java.awt.Rectangle;
import org.junit.jupiter.api.Test;

class UiSizingTest {
    @Test void sizesFitBothLargeAndSmallScreens() {
        assertEquals(new Dimension(1500, 900), UiSizing.fit(1500, 900, new Rectangle(2400, 1400), 0.85));
        assertEquals(new Dimension(870, 612), UiSizing.fit(1500, 900, new Rectangle(1024, 720), 0.85));
        assertEquals(30, UiSizing.pixels(20, 1.5));
    }
}
