<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Contracts\DispatchableFromNative;

/**
 * The office's answer to Live.Subscribe: the channel was joined, or refused (a wrong or old signature).
 */
class LiveJoined implements DispatchableFromNative
{
    use Dispatchable;

    public function __construct(public string $channel, public bool $joined = true) {}
}
