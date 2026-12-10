new TypeIt("#tqyhq", {
    loop: true,
    cursorSpeed: 1000,
    speed: 100
})
    .type("ZXF & HQ")
    .pause(2000)
    .delete(null, {
        delay: 500
    })
    .type("一起走过的第一个1000天")
    .pause(3000)
    .go();

new TypeIt('#talkTohq', {
    lifeLike: true,
    cursorSpeed: 1000,
    waitUntilVisible: true,
    speed: 100
}).go();
