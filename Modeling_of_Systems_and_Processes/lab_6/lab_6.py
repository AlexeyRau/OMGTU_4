"""ЛР № 6. Матричная игра, вариант 15. Запуск из папки lab_6."""

# %% Исходные данные и чистые стратегии
import matplotlib.pyplot as plt
import numpy as np

M = np.array([[0.1, 0.8, 0.4],
              [0.3, 0.9, 0.7],
              [0.6, 0.5, 0.8]])
N = 10_000
SEED = 15
print("Платёжная матрица", M, sep="\n")
low = M.min(axis=1)
high = M.max(axis=0)
alpha, beta = low.max(), high.min()
print("Минимумы строк:", low, "Максимумы столбцов:", high)
print(f"Максимин A{low.argmax()+1}, α = {alpha}")
print(f"Минимакс B{high.argmin()+1}, β = {beta}")
saddle = np.isclose(alpha, beta)
print("Седловая точка:", "есть" if saddle else "нет")

# %% Редукция по строгому доминированию
def reduce_game(matrix):
    rows, cols = (list(range(size)) for size in matrix.shape)
    while True:
        game = matrix[np.ix_(rows, cols)]
        # B минимизирует выигрыш A, поэтому сравниваем -game.T
        for name, ids, vectors in (("A", rows, game), ("B", cols, -game.T)):
            pairs = ((i, j) for i, x in enumerate(vectors)
                     for j, y in enumerate(vectors) if np.all(x > y))
            pair = next(pairs, None)
            if pair is not None:
                i, j = pair
                print(f"{name}{ids[i]+1} доминирует над {name}{ids[j]+1}")
                ids.pop(j)
                break
        else:
            return rows, cols, game


rows, cols, game = reduce_game(M)
print("Строки:", np.array(rows)+1, "Столбцы:", np.array(cols)+1)
print(game)

# %% Решение игры и проверка на исходной матрице
def check_probabilities(probs):
    if not np.all((0 <= probs) & (probs <= 1)):
        raise ValueError("Вероятность вне диапазона [0, 1]")
    if not np.isclose(probs.sum(), 1, atol=1e-12, rtol=0):
        raise ValueError("Сумма вероятностей отличается от единицы")


p, q = (np.zeros(size) for size in M.shape)
if saddle:
    p[low.argmax()] = q[high.argmin()] = 1
    v = alpha
else:
    # Для варианта 15 после редукции остаётся игра 2 × 2.
    (a, b), (c, d) = game
    den = a - b - c + d
    p[rows] = [(d - c) / den, (a - b) / den]
    q[cols] = [(d - b) / den, (a - c) / den]
    v = (a*d - b*c) / den

check_probabilities(p)
check_probabilities(q)
by_col, by_row = p @ M, M @ q
np.testing.assert_allclose([by_col.min(), by_row.max(), p @ M @ q], v)
print("p* =", p, "\nq* =", q)
print("Против столбцов B:", by_col)
print("Против строк A:", by_row)
print(f"Цена игры v = {v:.9f}")

# %% Независимый выбор стратегий в N партиях
rng = np.random.default_rng(SEED)
I = rng.choice(len(p), size=N, p=p)
J = rng.choice(len(q), size=N, p=q)
h = M[I, J]
k = np.arange(1, N + 1)
means = h.cumsum() / k
delta = abs(h.mean() - v)
print(f"Число партий: {N}, средний выигрыш: {h.mean():.6f}")
print(f"Абсолютное отклонение: {delta:.9f}")
print(f"Относительное отклонение: {100*delta/abs(v):.5f} %")
print(f"Стандартная ошибка среднего: {h.std(ddof=1)/np.sqrt(N):.6f}")
for n in [10, 100, 1000, 5000, N]:
    print(f"После {n:5} партий: {means[n-1]:.6f}")

# %% Ожидаемые и фактические частоты
print("Ход   Вероятность   Ожидалось   Выпало    Доля")
for name, probs, draws in [("A", p, I), ("B", q, J)]:
    counts = np.bincount(draws, minlength=len(probs))
    for i, (prob, num) in enumerate(zip(probs, counts), 1):
        print(f"{name}{i}    {prob:10.6f}  {N*prob:10.2f}"
              f"   {num:6}  {num/N:7.4f}")

# %% График сходимости
fig, ax = plt.subplots(figsize=(9, 4.5), layout="constrained")
ax.plot(k, means, color="#126487", lw=1.5, label="Накопленное среднее")
ax.axhline(v, ls="--", color="#ba491e", lw=1.6, label=f"v = {v:.6f}")
ax.set_xscale("log")
ticks = [1, 10, 100, 1000, N]
ax.set_xticks(ticks, [f"{t:,}".replace(",", " ") for t in ticks])
ax.set(xlim=(1, N), xlabel="Число партий (логарифмическая шкала)",
       ylabel="Средний выигрыш A, п. п.")
ax.grid(alpha=0.25)
ax.spines[["top", "right"]].set_visible(False)
ax.legend(frameon=False, loc="upper right")
if plt.get_backend().lower() != "agg":
    plt.show()
