-- Token buckets, checked together: the request is counted only if every bucket allows it.
-- KEYS[i] bucket; ARGV[2i-1] capacity, ARGV[2i] window in ms in which a full bucket refills.
-- Returns 0 when allowed, otherwise the wait in ms.
local time = redis.call('TIME')
local now = time[1] * 1000 + math.floor(time[2] / 1000)
local left = {}
local wait = 0
for i, key in ipairs(KEYS) do
  local capacity = tonumber(ARGV[2 * i - 1])
  local perMs = capacity / tonumber(ARGV[2 * i])
  local state = redis.call('HMGET', key, 'tokens', 'at')
  local tokens = tonumber(state[1]) or capacity
  local at = tonumber(state[2]) or now
  tokens = math.min(capacity, tokens + math.max(0, now - at) * perMs)
  left[i] = tokens
  if tokens < 1 then
    wait = math.max(wait, math.ceil((1 - tokens) / perMs))
  end
end
if wait > 0 then
  return wait
end
for i, key in ipairs(KEYS) do
  redis.call('HSET', key, 'tokens', tostring(left[i] - 1), 'at', now)
  redis.call('PEXPIRE', key, ARGV[2 * i])
end
return 0
