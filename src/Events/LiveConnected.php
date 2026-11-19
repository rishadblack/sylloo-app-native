<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Contracts\DispatchableFromNative;

/**
 * The live socket is open (Live.Start): `socketId` is what the office signs a private channel for. `reconnected`:
 * the socket was lost and opened again, so commands sent meanwhile may be lost (the app asks the office for its state).
 */
class LiveConnected implements DispatchableFromNative
{
    use Dispatchable;

    public function __construct(public string $socketId, public bool $reconnected = false) {}
}
