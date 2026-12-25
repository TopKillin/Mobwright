package com.example.mobwright.patrol;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Where guards walk. A route with one point is a guard post: they stand there, and come back after a fight.
 *
 * @param pause ticks they stand still at every point
 * @param loop true to walk from the last point straight to the first one, false to go back the way they came
 */
public record Route(List<Point> points, int pause, boolean loop) {
    /** @param yaw the way they look while they wait here */
    public record Point(BlockPos pos, float yaw) {
        static final Codec<Point> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Point::pos),
                Codec.FLOAT.optionalFieldOf("yaw", 0f).forGetter(Point::yaw)
        ).apply(instance, Point::new));
    }

    public static final int NORMAL_WAIT = 40;
    public static final Route EMPTY = new Route(List.of(), NORMAL_WAIT, false);

    static final Codec<Route> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Point.CODEC.listOf().fieldOf("points").forGetter(Route::points),
            Codec.INT.optionalFieldOf("wait", NORMAL_WAIT).forGetter(Route::pause),
            Codec.BOOL.optionalFieldOf("loop", false).forGetter(Route::loop)
    ).apply(instance, Route::new));

    public Route {
        points = List.copyOf(points);
        pause = Math.max(0, pause);
    }

    public Route with(Point point) {
        List<Point> more = new ArrayList<>(points);
        more.add(point);
        return new Route(more, pause, loop);
    }

    public Route withWait(int ticks) { return new Route(points, ticks, loop); }

    public Route withLoop(boolean loops) { return new Route(points, pause, loops); }
}
