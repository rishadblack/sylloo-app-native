<?php

namespace Rishadblack\SyllooAppNative\Events;

use Illuminate\Foundation\Events\Dispatchable;
use Native\Mobile\Events\Concerns\BroadcastsGlobally;

/**
 * The answer of Push.Token: `status` ok (with `token`) | changed (Firebase renewed the token) | not_set_up (no google-services.json in the build) | failed.
 *
 * Heard by the app's Laravel listeners too (BroadcastsGlobally): the app listens with Event::listen, wherever the
 * person is, not only on one screen.
 */
class PushTokenAnswered implements BroadcastsGlobally
{
    use Dispatchable;

    public function __construct(
        public string $status,
        public ?string $id = null,
        public ?string $token = null,
    ) {}
}
