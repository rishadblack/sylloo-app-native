<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Concerns\BroadcastsGlobally;

/**
 * How far Update.Install's download is: `percent` 0–100 (null when the server names no size), `bytes` read so far.
 * Sent about every tenth of the file; the final answer is still {@see UpdateAnswered}. Heard by the app's Laravel
 * listeners too (BroadcastsGlobally).
 */
class UpdateProgress implements BroadcastsGlobally
{
    use Dispatchable;

    public function __construct(
        public ?string $id = null,
        public ?int $percent = null,
        public int $bytes = 0,
    ) {}
}
