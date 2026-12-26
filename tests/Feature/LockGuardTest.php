<?php

use Illuminate\Support\Sleep;
use Native\Mobile\Edge\Element;
use Native\Mobile\Edge\Elements\Column;
use Native\Mobile\Edge\NativeComponent;
use Native\Mobile\Edge\NavigationIntent;
use Native\Mobile\Testing\Native;
use Rishadblack\SyllooAppBase\Pin\Presence;
use Rishadblack\SyllooAppBase\Testing\PretendOffice;
use Rishadblack\SyllooAppBase\Testing\TestDevice;
use Rishadblack\SyllooAppNative\Faces;

/*
 * The lock can not be walked around (audit H1, H2): Back on a shared screen the device must pass first stays there,
 * an app screen asks again on each tap and when it is on top again, and a timed poll locks a till left alone.
 */

beforeEach(function () {
    Sleep::fake();
    PretendOffice::start();
    Native::fakeBridge();
    $this->device = TestDevice::bind();
    $this->device->enter($this->device->addMember());
});

/** An app's own screen with the trait; `taps` counts the actions that ran. */
function appScreen(): NativeComponent
{
    return new class extends NativeComponent
    {
        use Faces\NeedsReadyDevice;

        public int $taps = 0;

        public function mount(): void
        {
            $this->deviceReady();
        }

        public function render(): Element
        {
            return new Column;
        }

        /** @param  array<string, mixed>  $event */
        public function tapWith(array $event): void
        {
            $this->dispatchUiEvent($event);
        }
    };
}

describe('Back (audit H1)', function () {
    it('stays on Lock while the device is locked: the screen underneath never shows', function () {
        app(Presence::class)->lock();

        Native::test(Faces\Lock::class)->pressBack()->assertNoNavigation();
    });

    it('sends Lock to the phone again after a refused Back: Android took it off by itself', function () {
        app(Presence::class)->lock();
        $bridge = Native::fakeBridge();

        $lock = Native::test(Faces\Lock::class);
        $frames = [json_encode($bridge->lastPublish())];

        foreach (range(1, 3) as $press) {
            $lock->pressBack()->assertNoNavigation()->assertSee('Locked');
            $frames[] = json_encode($bridge->lastPublish());
        }

        // Android ignores a frame equal to the one it has.
        expect(array_unique($frames))->toHaveCount(4);
    });

    it('stays on Sign in while nobody is in', function () {
        app(Presence::class)->leave();

        Native::test(Faces\SignIn::class)->pressBack()->assertNoNavigation();
    });

    it('goes back as usual from a screen opened on top of Lock (About)', function () {
        app(Presence::class)->lock();

        Native::test(Faces\About::class)->pressBack()->assertWentBack();
    });
});

describe('idle lock (audit H2)', function () {
    it('locks a till whose poll looks every minute: the poll never starts the idle time again', function () {
        foreach (range(1, 4) as $minute) {
            $this->travel(1)->minutes();
            expect(Faces\ReadyDevice::screen())->toBeNull();
        }

        $this->travel(1)->minutes();

        expect(Faces\ReadyDevice::screen())->toBe('lock')
            ->and(app(Presence::class)->isLocked())->toBeTrue();
    });

    it('starts the idle time again when the person does something', function () {
        $this->travel(4)->minutes();
        expect(Faces\ReadyDevice::screen(touch: true))->toBeNull();

        $this->travel(4)->minutes();

        expect(Faces\ReadyDevice::screen())->toBeNull();
    });

    it('locks on the first tap after the idle time, and the tapped action does not run', function () {
        $screen = appScreen();
        $screen->mount();
        $this->travel(6)->minutes();

        $screen->tapWith(['type' => 1, 'callback_id' => 999]);

        expect($screen->getNavigationIntent()?->type)->toBe(NavigationIntent::REPLACE)
            ->and($screen->getNavigationIntent()?->uri)->toEndWith('/lock')
            ->and(app(Presence::class)->isLocked())->toBeTrue();
    });

    it('asks again when an app screen is on top again (Back from a shared screen)', function () {
        $screen = appScreen();
        $screen->mount();
        $screen->resetNavigationIntent();
        app(Presence::class)->lock();

        $screen->onResume();

        expect($screen->getNavigationIntent()?->uri)->toEndWith('/lock');
    });
});
