package com.brakit.support;

import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;

// Minimal SSE client for tests: collects the named events of a tournament's stream as they arrive
public class EventStream implements AutoCloseable {

	public record Event(String name, String data) {
		public JsonPath json() {
			return JsonPath.from(data);
		}
	}

	private static final Event END = new Event("<end>", "");
	private static final HttpClient CLIENT = HttpClient.newHttpClient();

	private final HttpResponse<Stream<String>> response;
	private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
	private final AtomicInteger comments = new AtomicInteger();

	private EventStream(HttpResponse<Stream<String>> response) {
		this.response = response;
		Thread.ofVirtual().start(this::read);
	}

	// Returns once the response headers arrive; token may be null for an anonymous viewer
	public static EventStream open(long tournamentId, String token) throws Exception {
		var request = HttpRequest.newBuilder(URI.create(
				"http://localhost:%d/api/tournaments/%d/events".formatted(RestAssured.port, tournamentId)))
			.header("Accept", "text/event-stream");
		if (token != null) {
			request.header("Authorization", "Bearer " + token);
		}
		var response = CLIENT.sendAsync(request.build(), HttpResponse.BodyHandlers.ofLines())
			.get(10, TimeUnit.SECONDS);
		return new EventStream(response);
	}

	public int statusCode() {
		return response.statusCode();
	}

	public int comments() {
		return comments.get();
	}

	// The next named event; fails if none arrives in time or the stream ended
	public Event next() throws InterruptedException {
		var event = events.poll(5, TimeUnit.SECONDS);
		if (event == null) {
			throw new AssertionError("No event arrived within 5 seconds");
		}
		if (event == END) {
			throw new AssertionError("The stream ended");
		}
		return event;
	}

	// The next event with this name, skipping others
	public Event next(String name) throws InterruptedException {
		while (true) {
			var event = next();
			if (event.name().equals(name)) {
				return event;
			}
		}
	}

	// Fails if a named event arrives within the given time
	public void assertNoEvent(Duration wait) throws InterruptedException {
		var event = events.poll(wait.toMillis(), TimeUnit.MILLISECONDS);
		if (event != null && event != END) {
			throw new AssertionError("Unexpected event " + event);
		}
	}

	// True once the server closes the stream within the given time
	public boolean awaitEnd(Duration wait) throws InterruptedException {
		var deadline = System.nanoTime() + wait.toNanos();
		while (System.nanoTime() < deadline) {
			if (events.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS) == END) {
				return true;
			}
		}
		return false;
	}

	private void read() {
		String name = null;
		var data = new StringBuilder();
		try (var lines = response.body()) {
			for (var line : (Iterable<String>) lines::iterator) {
				if (line.startsWith(":")) {
					comments.incrementAndGet();
				} else if (line.startsWith("event:")) {
					name = line.substring(6).trim();
				} else if (line.startsWith("data:")) {
					data.append(line.substring(5).trim());
				} else if (line.isEmpty() && name != null) {
					events.add(new Event(name, data.toString()));
					name = null;
					data.setLength(0);
				}
			}
		} catch (UncheckedIOException | IllegalStateException e) {
			// Closed by close(), possibly before reading began, or by the server
		} finally {
			events.add(END);
		}
	}

	@Override
	public void close() {
		response.body().close();
	}
}
