import { SELF } from "cloudflare:test";
import { describe, it, expect } from "vitest";

describe("unchart weather proxy", () => {
	it("only answers /weather", async () => {
		const response = await SELF.fetch("https://example.com/");
		expect(response.status).toBe(404);
	});

	it("rejects ids that are not CoinGecko ids", async () => {
		const response = await SELF.fetch("https://example.com/weather?ids=%3Cscript%3E");
		expect(response.status).toBe(400);
	});
});
