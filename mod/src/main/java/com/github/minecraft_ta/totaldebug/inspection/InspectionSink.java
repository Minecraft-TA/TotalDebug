package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Notice;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;

/** Receives what one provider contributes to an inspection. */
public interface InspectionSink {
    /** Starts an aspect. Each aspect id may be started once per inspection. */
    AspectBuilder aspect(String id, String title, Presentation presentation);

    /** Offers a diagnosis; the one with the highest priority is kept. */
    void diagnosis(int priority, Diagnosis diagnosis);

    void notice(Notice notice);

    interface AspectBuilder {
        /** Adds a fact, or counts it as omitted once the aspect's fact limit is reached. */
        AspectBuilder fact(Fact fact);

        AspectBuilder link(Link link);

        /** Records facts the provider chose not to enumerate. */
        AspectBuilder omitted(int count);
    }
}
