<?php

namespace Rishadblack\SyllooAppNative\Faces;

use Native\Mobile\Edge\CallbackRegistry;
use Rishadblack\SyllooAppBase\Language\Language;

/**
 * For an app's own native screen (a NativeComponent): call {@see self::deviceReady()} first in mount(); when the phone
 * is not ready it replaces the screen with the shared one it must show ({@see ReadyDevice}) and returns false.
 *
 *     public function mount(): void
 *     {
 *         if (! $this->deviceReady()) {
 *             return;
 *         }
 *         // … the screen's own work
 *     }
 *
 * The trait also asks again (audit H1, H2):
 * - on each tap, text or choice of the person ({@see self::dispatchUiEvent()}): the idle lock is checked before the
 *   action runs, and the tap starts the idle time again;
 * - when the screen is on top again after the one above it closed ({@see self::onResume()}), so Back from a shared
 *   screen never shows this screen on a locked phone. A screen with its own onResume() calls deviceReady() there.
 */
trait NeedsReadyDevice
{
    protected function deviceReady(): bool
    {
        Language::apply();

        $screen = ReadyDevice::screen(touch: true);

        if ($screen === null) {
            return true;
        }

        // Called from mount(), before NativePHP has made the screen's callback list: replace() draws a last frame of
        // this screen on the way out, which needs that list ("must not be accessed before initialization").
        $this->nativeCallbacks ??= new CallbackRegistry;
        $this->replace(NativeRoutes::path($screen) ?? '/');

        return false;
    }

    public function onResume(): void
    {
        $this->deviceReady();
    }

    /**
     * @param  array<string, mixed>  $event
     */
    protected function dispatchUiEvent(array $event): void
    {
        if (! $this->deviceReady()) {
            return;
        }

        parent::dispatchUiEvent($event);
    }
}
