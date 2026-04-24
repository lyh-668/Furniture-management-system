const API_BASE = "/api/furniture";

const form = document.getElementById("furniture-form");
const itemIdInput = document.getElementById("item-id");
const nameInput = document.getElementById("name");
const categoryInput = document.getElementById("category");
const priceInput = document.getElementById("price");
const stockInput = document.getElementById("stock");
const tableBody = document.getElementById("table-body");
const cancelEditBtn = document.getElementById("cancel-edit");

const searchInput = document.getElementById("search");
const searchBtn = document.getElementById("search-btn");
const categoryFilter = document.getElementById("category-filter");
const resetBtn = document.getElementById("reset-btn");

let currentSearch = "";
let currentCategory = "";

async function loadItems(search = "", category = "") {
  let url = API_BASE;
  const params = new URLSearchParams();
  if (search) params.append("search", search);
  if (category) params.append("category", category);
  if (params.toString()) url += "?" + params.toString();

  const res = await fetch(url);
  const items = await res.json();
  renderTable(items);
}

async function loadCategories() {
  const res = await fetch(`${API_BASE}/categories`);
  const categories = await res.json();
  
  const currentValue = currentCategory || categoryFilter.value;
  categoryFilter.innerHTML = '<option value="">全部分类</option>';
  
  for (const cat of categories) {
    const option = document.createElement("option");
    option.value = cat;
    option.textContent = cat;
    if (cat === currentValue) option.selected = true;
    categoryFilter.appendChild(option);
  }
  
  if (currentValue && categories.includes(currentValue)) {
    categoryFilter.value = currentValue;
  }
}

function refreshItems() {
  loadItems(currentSearch, currentCategory);
}

async function refreshWithFilters() {
  await loadCategories();
  refreshItems();
}

function renderTable(items) {
  tableBody.innerHTML = "";
  for (const item of items) {
    const tr = document.createElement("tr");
    tr.innerHTML = `
      <td>${item.id}</td>
      <td>${item.name}</td>
      <td>${item.category}</td>
      <td>${Number(item.price).toFixed(2)}</td>
      <td>${item.stock}</td>
      <td>
        <button data-action="edit" data-id="${item.id}">编辑</button>
        <button class="danger" data-action="delete" data-id="${item.id}">删除</button>
      </td>
    `;
    tableBody.appendChild(tr);
  }
}

form.addEventListener("submit", async (e) => {
  e.preventDefault();

  const payload = {
    name: nameInput.value.trim(),
    category: categoryInput.value.trim(),
    price: Number(priceInput.value),
    stock: Number(stockInput.value)
  };

  if (!payload.name || !payload.category || Number.isNaN(payload.price) || Number.isNaN(payload.stock)) {
    alert("请完整填写表单。");
    return;
  }

  const id = itemIdInput.value;
  const method = id ? "PUT" : "POST";
  const url = id ? `${API_BASE}/${id}` : API_BASE;

  const res = await fetch(url, {
    method,
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload)
  });

  if (!res.ok) {
    alert("保存失败，请检查输入。");
    return;
  }

  resetForm();
  refreshWithFilters();
});

cancelEditBtn.addEventListener("click", () => {
  resetForm();
});

searchBtn.addEventListener("click", () => {
  currentSearch = searchInput.value.trim();
  refreshItems();
});

searchInput.addEventListener("keypress", (e) => {
  if (e.key === "Enter") {
    currentSearch = searchInput.value.trim();
    refreshItems();
  }
});

categoryFilter.addEventListener("change", () => {
  currentCategory = categoryFilter.value;
  refreshItems();
});

resetBtn.addEventListener("click", () => {
  searchInput.value = "";
  categoryFilter.value = "";
  currentSearch = "";
  currentCategory = "";
  refreshItems();
});

tableBody.addEventListener("click", async (e) => {
  const btn = e.target.closest("button");
  if (!btn) return;

  const id = btn.dataset.id;
  const action = btn.dataset.action;
  if (!id || !action) return;

  if (action === "delete") {
    if (!confirm("确定删除这条家具记录吗？")) return;
    const res = await fetch(`${API_BASE}/${id}`, { method: "DELETE" });
    if (!res.ok) {
      alert("删除失败。");
      return;
    }
    refreshWithFilters();
    return;
  }

  if (action === "edit") {
    const row = btn.closest("tr");
    if (!row) return;
    itemIdInput.value = id;
    nameInput.value = row.children[1].textContent;
    categoryInput.value = row.children[2].textContent;
    priceInput.value = row.children[3].textContent;
    stockInput.value = row.children[4].textContent;
  }
});

function resetForm() {
  itemIdInput.value = "";
  form.reset();
}

refreshWithFilters();
