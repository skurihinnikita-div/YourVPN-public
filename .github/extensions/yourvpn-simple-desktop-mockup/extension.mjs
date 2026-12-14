import http from "node:http";
import fs from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { createCanvas, CanvasError, joinSession } from "@github/copilot-sdk/extension";

const here = path.dirname(fileURLToPath(import.meta.url));
const servers = new Map();
const states = new Map();

const canvas = createCanvas({
  id: "yourvpn-simple-desktop-mockup",
  displayName: "YOURVPN — простой интерфейс",
  description: "Макет простого интерфейса YOURVPN для Windows",
  inputSchema: {
    type: "object",
    properties: {
      state: { type: "string", enum: ["disconnected", "connecting", "connected"], default: "disconnected" }
    }
  },
  actions: [
    {
      name: "setState",
      description: "Переключить состояние макета",
      inputSchema: {
        type: "object",
        required: ["state"],
        properties: {
          state: { type: "string", enum: ["disconnected", "connecting", "connected"] }
        }
      },
      handler: async (ctx) => {
        const state = ctx.input?.state;
        if (!["disconnected", "connecting", "connected"].includes(state)) {
          throw new CanvasError("invalid_state", "Неизвестное состояние");
        }
        states.set(ctx.instanceId, state);
        return { state };
      }
    }
  ],

  open: async (ctx) => {
    states.set(ctx.instanceId, ctx.input?.state ?? "disconnected");

    const server = http.createServer(async (request, response) => {
      try {
        const url = new URL(request.url ?? "/", "http://127.0.0.1");

        if (url.pathname === "/api/state") {
          response.writeHead(200, { "content-type": "application/json; charset=utf-8" });
          response.end(JSON.stringify({ state: states.get(instanceId) ?? "disconnected" }));
          return;
        }

        if (url.pathname === "/api/set-state" && request.method === "POST") {
          const chunks = [];
          for await (const chunk of request) chunks.push(chunk);
          let body;
          try {
            body = JSON.parse(Buffer.concat(chunks).toString("utf8"));
          } catch {
            throw new CanvasError("invalid_json", "Некорректный JSON");
          }
          if (!["disconnected", "connecting", "connected"].includes(body.state)) {
            throw new CanvasError("invalid_state", "Неизвестное состояние");
          }
          states.set(instanceId, body.state);
          response.writeHead(200, { "content-type": "application/json; charset=utf-8" });
          response.end(JSON.stringify({ state: body.state }));
          return;
        }

        const fileName = url.pathname === "/" ? "index.html" : url.pathname.slice(1);
        const filePath = path.resolve(here, "assets", fileName);
        if (!filePath.startsWith(path.resolve(here, "assets"))) {
          response.writeHead(403);
          response.end("Forbidden");
          return;
        }
        const content = await fs.readFile(filePath);
        const contentType = fileName.endsWith(".css")
          ? "text/css; charset=utf-8"
          : fileName.endsWith(".js")
            ? "text/javascript; charset=utf-8"
            : "text/html; charset=utf-8";
        response.writeHead(200, { "content-type": contentType });
        response.end(content);
      } catch (error) {
        if (error instanceof CanvasError) {
          response.writeHead(400, { "content-type": "application/json; charset=utf-8" });
          response.end(JSON.stringify({ code: error.code, message: error.message }));
          return;
        }
        response.writeHead(500);
        response.end("Internal Server Error");
      }
    });

    await new Promise((resolve, reject) => {
      server.once("error", reject);
      server.listen(0, "127.0.0.1", resolve);
    });

    const address = server.address();
    servers.set(ctx.instanceId, server);
    return `http://127.0.0.1:${address.port}/`;
  },

  onClose: async (ctx) => {
    const server = servers.get(ctx.instanceId);
    if (server) {
      servers.delete(ctx.instanceId);
      await new Promise((resolve) => server.close(resolve));
    }
  },

});

await joinSession({ canvases: [canvas] });
