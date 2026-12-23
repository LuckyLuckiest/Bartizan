package org.luckyraven.bartizan.api.raytrace;

/**
 * A {@link RayTargetProvider}'s answer: the provider's own object and how far along the ray it was hit.
 */
public final class RayTarget {

	private final Object handle;
	private final double distance;

	/**
	 * @throws IllegalArgumentException unless {@code distance} is finite and {@code >= 0}
	 */
	public RayTarget(Object handle, double distance) {
		if (!Double.isFinite(distance) || distance < 0) {
			throw new IllegalArgumentException("distance must be finite and >= 0, got " + distance);
		}
		this.handle   = handle;
		this.distance = distance;
	}

	/**
	 * @return the provider's own object; listeners test it with {@code instanceof}
	 */
	public Object handle() {
		return handle;
	}

	/**
	 * @return the distance from the step's origin to the hit, in blocks
	 */
	public double distance() {
		return distance;
	}

}
