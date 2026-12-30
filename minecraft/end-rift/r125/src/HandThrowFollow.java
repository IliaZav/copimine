package me.copimine.fabric.event;
/** T34 improves only held-target tracking during large visible windup, not the release impulse.
 * Native AABB and displacement guards remain exactly the same. */
final class HandThrowFollow{static double gain(int age){return age>=28?.72:.46;}}

