const connectButton = document.getElementById("connectButton");
const statusText = document.getElementById("statusText");
const subscription = document.getElementById("subscription");
const locationName = document.getElementById("locationName");
const locations = ["Лос-Анджелес", "Прага", "Амстердам", "Румыния"];
let selectedLocation = 0;

async function setState(state) {
  await fetch("/api/set-state", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ state })
  });
  await render();
}

async function render() {
  const response = await fetch("/api/state");
  const { state } = await response.json();

  document.body.classList.remove("disconnected", "connecting", "connected");
  document.body.classList.add(state);

  if (state === "connected") {
    statusText.textContent = locations[selectedLocation];
    connectButton.setAttribute("aria-label", "Отключить");
  } else if (state === "connecting") {
    statusText.textContent = "Подключение";
    connectButton.setAttribute("aria-label", "Отменить подключение");
  } else {
    statusText.textContent = "Отключено";
    connectButton.setAttribute("aria-label", "Подключиться");
  }

  document.querySelectorAll("[data-state]").forEach((button) => {
    button.setAttribute("aria-pressed", String(button.dataset.state === state));
  });
}

connectButton.addEventListener("click", async () => {
  const body = document.body;
  if (body.classList.contains("connected")) {
    await setState("disconnected");
  } else if (body.classList.contains("connecting")) {
    await setState("disconnected");
  } else {
    await setState("connecting");
  }
});

document.querySelectorAll("[data-state]").forEach((button) => {
  button.addEventListener("click", () => setState(button.dataset.state));
});

function changeLocation(direction) {
  selectedLocation = (selectedLocation + direction + locations.length) % locations.length;
  locationName.textContent = locations[selectedLocation];
  if (document.body.classList.contains("connected")) {
    statusText.textContent = locations[selectedLocation];
  }
}

document.getElementById("previousLocation").addEventListener("click", () => changeLocation(-1));
document.getElementById("nextLocation").addEventListener("click", () => changeLocation(1));

render();
