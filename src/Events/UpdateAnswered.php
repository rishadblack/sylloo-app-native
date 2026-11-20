<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Concerns\BroadcastsGlobally;

/**
 * The answer of Update.Install: `status` installing | permission_needed | checksum | failed.
 *
 * Heard by the app's Laravel listeners too (BroadcastsGlobally): the app listens with Event::listen, wherever the
 * person is, not only on one screen.
 */
class UpdateAnswered implements BroadcastsGlobally
{
    use Dispatchable;

    public function __construct(
        public string $status,
        public ?string $id = null,
        public ?string $message = null,
    ) {}
}
