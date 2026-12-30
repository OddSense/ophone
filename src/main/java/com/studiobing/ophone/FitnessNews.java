package com.studiobing.ophone;

/** Tells the player about closed rings and new awards. */
final class FitnessNews implements Fitness.News {
    private final Phone phone;

    FitnessNews(Phone phone) {
        this.phone = phone;
    }

    @Override
    public void closed(Fitness.Ring ring, boolean all) {
        if (reading()) return;
        String title = all ? Canvas.say("rings_closed") : Canvas.say("ring_closed", ring.title());
        String text = all ? Canvas.say("fitness.today") : Canvas.say("fitness.reached", FitnessPage.number(phone.fitness.goal(ring)), ring.unit());
        phone.notices.post(App.FITNESS, "rings", title, text, () -> phone.open(App.FITNESS));
    }

    @Override
    public void earned(Award award) {
        phone.notices.post(App.FITNESS, award.name(), Canvas.say("new_award"), award.title(), () -> phone.open(App.FITNESS, FitnessPage.AWARD + award.name()));
    }

    /** Whoever's looking at the rings sees it there. */
    private boolean reading() {
        return phone.used() && !phone.locked() && phone.page() instanceof FitnessPage;
    }
}
