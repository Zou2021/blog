var swiper = new Swiper('.swiper-container-lovehq1', {
    pagination: '.swiper-pagination-lovehq1',
    paginationClickable: true,
    spaceBetween: 30,
});

var swiper = new Swiper('.swiper-container-lovehq2', {
    pagination: '.swiper-pagination-lovehq2',
    effect: 'coverflow',
    grabCursor: true,
    centeredSlides: true,
    slidesPerView: 'auto',
    coverflow: {
        rotate: 50,
        stretch: 0,
        depth: 100,
        modifier: 1,
        slideShadows: true
    }
});

var swiper = new Swiper('.swiper-container-lovehq3', {
    pagination: '.swiper-pagination-lovehq3',
    effect: 'flip',
    grabCursor: true,
    nextButton: '.swiper-button-next-lovehq3',
    prevButton: '.swiper-button-prev-lovehq3'
});