<?php

namespace Rishadblack\SyllooAppNative\Faces;

use Rishadblack\SyllooAppBase\Screens\FirstScreen;

/**
 * The native twin of the base's `sylloo.device` middleware, for the app's own native screens (native routes have no
 * HTTP middleware). Both ask the base's FirstScreen, so the order and the rules live once.
 */
final class ReadyDevice
{
    /**
     * The shared screen (a name of NativeRoutes::FACES) the phone must show first, or null when it is ready.
     *
     * Only a look that is the person's doing (a screen opens, a tap: `$touch = true`) starts the idle time again. A
     * timed poll asks with the default `false`, so it locks a till left alone but never keeps it open (audit H2: the
     * till's poll every minute used to reset the idle time, so it never locked).
     */
    public static function screen(bool $touch = false): ?string
    {
        return app(FirstScreen::class)->name($touch);
    }
}
