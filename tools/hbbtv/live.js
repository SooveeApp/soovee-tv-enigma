/*
 * Soovee TV: live streams of the stations' pages. TN sends an endless transport stream (MPEG-TS), which televisions play
 * and a browser does not; mpegts.js repacks it. Joined into ORB's player page before it starts (tools/hbbtv/build.sh).
 * The app fetches the stream for us (HbbtvView), because its server does not let a page read it.
 */
(function() {
    const plain = hbbtv.objects.NativeProxy.initialise;
    const KNOWN = /\.(mp4|m4v|m4a|mp3|wav|webm|mpd|m3u8)$/i;
    const ours = (what, src) => location.origin + '/__soovee/' + what + '?u=' + encodeURIComponent(src);

    let library;
    function repacker() {
        library = library || new Promise((resolve, reject) => {
            const script = document.createElement('script');
            script.src = '/__soovee/mpegts.js';
            script.onload = () => resolve(window.mpegts);
            script.onerror = reject;
            document.head.appendChild(script);
        });
        return library;
    }

    function live(object, src, mpegts) {
        plain.call(object, ''); // everything the page listens to, only the source is another
        const player = mpegts.createPlayer({type: 'mpegts', isLive: true, url: ours('stream', src)},
            {lazyLoad: false, autoCleanupSourceBuffer: true, autoCleanupMaxBackwardDuration: 40, autoCleanupMinBackwardDuration: 20});
        player.on(mpegts.Events.ERROR, (type, detail) => {
            console.warn('soovee: live stream ' + type + ' ' + detail);
            object.dispatchEvent(Object.assign(new Event('__orb_onerror__'),
                {error: {code: type === mpegts.ErrorTypes.NETWORK_ERROR ? 1 : 4, message: String(detail)}}));
        });
        object.orb_unload = function() {
            delete object.orb_unload;
            player.destroy();
            return object.orb_unload();
        };
        player.attachMediaElement(object);
        player.load();
    }

    hbbtv.mediaManager.registerObject({
        getName: () => 'native',
        getSupportedExtensions: () => ['mp4', 'mp3', 'wav', 'mpeg'],
        getSupportedContentTypes: () => ['video/mp4', 'audio/mp4', 'audio/mpeg', 'video/mpeg'],
        initialise(object, src) {
            if (!/^https?:/i.test(src) || KNOWN.test(src.split(/[?#]/)[0]) || !window.MediaSource) return plain.call(object, src);
            // The page may give the stream up before we know what it is.
            let wanted = true;
            object.orb_unload = () => {
                wanted = false;
                return Promise.resolve();
            };
            const go = (start) => {
                if (!wanted) return;
                delete object.orb_unload;
                start();
            };
            fetch(ours('kind', src)).then((answer) => answer.text())
                .then((kind) => kind === 'ts' ? repacker() : null)
                .then((mpegts) => go(() => mpegts ? live(object, src, mpegts) : plain.call(object, src)))
                .catch(() => go(() => plain.call(object, src)));
        },
    });
})();
