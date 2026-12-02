package io.github.knap43.township.worker;

/** What a worker does during working hours, one server tick at a time. */
interface JobBehavior {
    void tick(WorkContext c);

    /** Called when the worker stops working, to release anything it holds on to. */
    default void stop(WorkContext c) {
    }
}
