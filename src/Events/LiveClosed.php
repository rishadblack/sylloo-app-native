<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Contracts\DispatchableFromNative;

/**
 * The live socket was lost (`closed`, `failed`); the phone opens it again after a growing pause (2 s … 60 s).
 */
class LiveClosed implements DispatchableFromNative
{
    use Dispatchable;

    public function __construct(public string $reason = 'failed') {}
}
