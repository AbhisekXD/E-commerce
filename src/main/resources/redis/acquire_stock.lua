-- KEYS = one stock key per variant, then the order key. ARGV = one quantity per variant, then the order TTL in seconds.
-- 1 = taken, 0 = sold out and nothing taken, -1 = stock not loaded.
local orderKey = KEYS[#KEYS]
if redis.call('EXISTS', orderKey) == 1 then return 1 end -- the same order asking again
local n = #KEYS - 1
for i = 1, n do
  local left = redis.call('GET', KEYS[i])
  if not left then return -1 end
  if tonumber(left) < tonumber(ARGV[i]) then return 0 end
end
local taken = {}
for i = 1, n do
  redis.call('DECRBY', KEYS[i], ARGV[i])
  taken[i] = {KEYS[i], ARGV[i]}
end
redis.call('SET', orderKey, cjson.encode(taken), 'EX', ARGV[#ARGV])
return 1
