package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarRepeatTest {
    private val car = CarRepeat.BLUETOOTH

    @Test fun whatTheCarTurnedOnGoesBackWhenItDisconnects() {
        val r = CarRepeat()
        r.setBySystem(car, RepeatMode.Off, RepeatMode.All)
        assertEquals(RepeatMode.Off, r.bluetoothGone())
        assertNull("only once", r.bluetoothGone())
    }

    @Test fun theCarSettingItAgainKeepsTheFirstMode() {
        val r = CarRepeat()
        r.setBySystem(car, RepeatMode.Off, RepeatMode.All)
        r.setBySystem(car, RepeatMode.All, RepeatMode.All)
        r.setBySystem(car, RepeatMode.All, RepeatMode.One)
        assertEquals(RepeatMode.Off, r.bluetoothGone())
    }

    @Test fun theCarSendingTheSameModeChangesNothing() {
        val r = CarRepeat()
        r.setBySystem(car, RepeatMode.All, RepeatMode.All)
        assertNull(r.bluetoothGone())
    }

    @Test fun aChoiceInTheAppIsKept() {
        val r = CarRepeat()
        r.setBySystem(car, RepeatMode.Off, RepeatMode.All)
        r.setInApp()
        assertNull(r.bluetoothGone())
    }

    @Test fun aChoiceFromOtherControlsIsKept() {
        val r = CarRepeat()
        r.setBySystem(car, RepeatMode.Off, RepeatMode.All)
        r.setBySystem("com.android.systemui", RepeatMode.All, RepeatMode.One)
        assertNull(r.bluetoothGone())
    }
}
